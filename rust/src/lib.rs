use jni::objects::JClass;
use jni::sys::{jint, jlong};
use jni::JNIEnv;

/// Skala dibatasi 30..=150 persen; hasil selalu genap.
fn scale(v: i32, percent: i32) -> i32 {
    ((v as i64 * percent.clamp(30, 150) as i64 / 100) as i32) & !1
}

#[no_mangle]
pub extern "system" fn Java_id_rtx_booster_Core_size(_e: JNIEnv, _c: JClass, w: jint, h: jint, p: jint) -> jlong {
    ((scale(w, p) as jlong) << 32) | scale(h, p) as jlong
}

#[no_mangle]
pub extern "system" fn Java_id_rtx_booster_Core_density(_e: JNIEnv, _c: JClass, d: jint, p: jint) -> jint {
    scale(d, p)
}
