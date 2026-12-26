use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;

/// Saved apps first, in their saved order, then new ones in the order given.
pub fn arrange(saved: &str, installed: &str) -> String {
    let installed: Vec<&str> = installed.split(',').collect();
    let mut result: Vec<&str> = saved.split(',').filter(|id| installed.contains(id)).collect();
    for id in installed {
        if !result.contains(&id) {
            result.push(id);
        }
    }
    result.join(",")
}

/// Moves `id` by `step` places, stopping at either end.
pub fn shift(list: &str, id: &str, step: i32) -> String {
    let mut items: Vec<&str> = list.split(',').collect();
    if let Some(from) = items.iter().position(|item| *item == id) {
        let item = items.remove(from);
        let to = (from as i64 + i64::from(step)).clamp(0, items.len() as i64);
        items.insert(to as usize, item);
    }
    items.join(",")
}

fn read(env: &mut JNIEnv, value: &JString) -> String {
    env.get_string(value).map(String::from).unwrap_or_default()
}

fn write(env: &mut JNIEnv, value: String) -> jstring {
    env.new_string(value).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_arrange(
    mut env: JNIEnv, _: JClass, saved: JString, installed: JString,
) -> jstring {
    let result = arrange(&read(&mut env, &saved), &read(&mut env, &installed));
    write(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_move(
    mut env: JNIEnv, _: JClass, list: JString, id: JString, step: jint,
) -> jstring {
    let result = shift(&read(&mut env, &list), &read(&mut env, &id), step);
    write(&mut env, result)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn keeps_saved_order_and_moves() {
        assert_eq!(arrange("c,gone,a", "a,b,c"), "c,a,b");
        assert_eq!(shift("a,b,c", "a", 1), "b,a,c");
        assert_eq!(shift("a,b,c", "c", 5), "a,b,c");
    }
}
