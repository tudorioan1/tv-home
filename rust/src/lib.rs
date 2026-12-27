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

/// One box-blur pass along rows, written transposed, so two calls blur both axes.
fn pass(src: &[u32], dst: &mut [u32], width: usize, height: usize, radius: usize) {
    for y in 0..height {
        let row = &src[y * width..(y + 1) * width];
        let at = |x: isize| row[x.clamp(0, width as isize - 1) as usize];
        let r = radius as isize;
        let mut sum = [0u32; 3];
        for x in -r..=r {
            for (c, s) in sum.iter_mut().enumerate() {
                *s += (at(x) >> (16 - 8 * c)) & 255;
            }
        }
        let n = 2 * radius as u32 + 1;
        for x in 0..width {
            dst[x * height + y] = 0xFF00_0000 | (sum[0] / n) << 16 | (sum[1] / n) << 8 | (sum[2] / n);
            let (add, drop) = (at(x as isize + r + 1), at(x as isize - r));
            for (c, s) in sum.iter_mut().enumerate() {
                *s = *s + ((add >> (16 - 8 * c)) & 255) - ((drop >> (16 - 8 * c)) & 255);
            }
        }
    }
}

pub fn box_blur(pixels: &mut [u32], width: usize, radius: usize) {
    if width == 0 || pixels.len() % width != 0 {
        return;
    }
    let height = pixels.len() / width;
    let mut other = vec![0; pixels.len()];
    for _ in 0..2 {
        pass(pixels, &mut other, width, height, radius);
        pass(&other, pixels, height, width, radius);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_blur(
    env: JNIEnv, _: JClass, array: jni::objects::JIntArray, width: jint, radius: jint,
) {
    let len = env.get_array_length(&array).unwrap_or(0).max(0) as usize;
    let mut buffer = vec![0; len];
    if env.get_int_array_region(&array, 0, &mut buffer).is_err() {
        return;
    }
    let mut pixels: Vec<u32> = buffer.iter().map(|&p| p as u32).collect();
    box_blur(&mut pixels, width.max(0) as usize, radius.max(0) as usize);
    for (out, p) in buffer.iter_mut().zip(pixels) {
        *out = p as i32;
    }
    let _ = env.set_int_array_region(&array, 0, &buffer);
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
