//! paion_core: concurrent health-data analysis library for the Paion Android app.
//!
//! The Kotlin side calls [`Java_com_paion_health_analysis_RustBridge_analyze`] with a JSON
//! string matching [`model::AnalysisInput`] and receives a JSON string matching
//! [`model::AnalysisOutput`]. All heavy math is CPU-bound and parallelised via rayon.

pub mod anomaly;
pub mod bridge;
pub mod correlation;
pub mod model;
pub mod stats;
pub mod trends;
pub mod window;

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use once_cell::sync::OnceCell;
use std::panic::{catch_unwind, AssertUnwindSafe};

static LOG_INIT: OnceCell<()> = OnceCell::new();

fn ensure_logging() {
    LOG_INIT.get_or_init(|| {
        #[cfg(target_os = "android")]
        {
            let _ = tracing_android::layer("paion_core")
                .map(|layer| {
                    use tracing_subscriber::prelude::*;
                    let _ = tracing_subscriber::registry().with(layer).try_init();
                });
        }
        #[cfg(not(target_os = "android"))]
        {
            let _ = tracing_subscriber::fmt().with_test_writer().try_init();
        }
    });
}

/// Throw a `java.lang.RuntimeException` with the given message. Best-effort;
/// if the throw itself fails there is no safe recovery so we simply return.
fn throw_runtime(env: &mut JNIEnv, msg: &str) {
    // If there's already a pending exception we must clear it first.
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    let _ = env.throw_new("java/lang/RuntimeException", msg);
}

/// Return a jstring containing the given Rust string, or a JVM null on failure.
fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    match env.new_string(s) {
        Ok(js) => js.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

/// JNI entry point: `RustBridge.analyze(inputJson: String): String`.
///
/// On error throws `java.lang.RuntimeException` and returns null.
#[no_mangle]
pub extern "system" fn Java_com_paion_health_analysis_RustBridge_analyze(
    mut env: JNIEnv,
    _class: JClass,
    input_json: JString,
) -> jstring {
    ensure_logging();

    let result = catch_unwind(AssertUnwindSafe(|| -> anyhow::Result<String> {
        let input: String = env.get_string(&input_json)
            .map_err(|e| anyhow::anyhow!("JNI get_string failed: {e}"))?
            .into();
        bridge::run_analysis(&input)
    }));

    match result {
        Ok(Ok(json)) => to_jstring(&mut env, &json),
        Ok(Err(e)) => {
            tracing::error!("analyze failed: {e:#}");
            throw_runtime(&mut env, &format!("paion_core analyze error: {e:#}"));
            std::ptr::null_mut()
        }
        Err(panic) => {
            let msg = if let Some(s) = panic.downcast_ref::<&str>() { (*s).to_string() }
                else if let Some(s) = panic.downcast_ref::<String>() { s.clone() }
                else { "unknown panic".into() };
            tracing::error!("analyze panic: {msg}");
            throw_runtime(&mut env, &format!("paion_core panic: {msg}"));
            std::ptr::null_mut()
        }
    }
}

/// Small probe used from Kotlin to verify the library loaded correctly.
#[no_mangle]
pub extern "system" fn Java_com_paion_health_analysis_RustBridge_version(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    to_jstring(&mut env, env!("CARGO_PKG_VERSION"))
}
