use jni::objects::{JClass, JString};
use jni::sys::{jint, jstring};
use jni::JNIEnv;

/// Saved apps first, in their saved order, then new ones in the order given.
pub fn arrange(saved: &str, installed: &str) -> String {
    let installed: Vec<&str> = installed.split(',').collect();
    let mut result: Vec<&str> = saved
        .split(',')
        .filter(|id| installed.contains(id))
        .collect();
    let mut seen = std::collections::HashSet::new();
    result.retain(|id| seen.insert(*id));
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
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_arrange(
    mut env: JNIEnv,
    _: JClass,
    saved: JString,
    installed: JString,
) -> jstring {
    let result = arrange(&read(&mut env, &saved), &read(&mut env, &installed));
    write(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_move(
    mut env: JNIEnv,
    _: JClass,
    list: JString,
    id: JString,
    step: jint,
) -> jstring {
    let result = shift(&read(&mut env, &list), &read(&mut env, &id), step);
    write(&mut env, result)
}

const MAX_RADIUS: usize = 64;

/// One pass along rows, written transposed, so two calls blur both axes.
/// Colours are weighted by alpha, so transparent pixels do not tint their neighbours.
fn pass(src: &[u32], dst: &mut [u32], width: usize, height: usize, radius: usize) {
    let r = radius as isize;
    let n = 2 * radius as u32 + 1;
    let parts = |p: u32| {
        let a = p >> 24;
        [
            ((p >> 16) & 255) * a,
            ((p >> 8) & 255) * a,
            (p & 255) * a,
            a,
        ]
    };
    for y in 0..height {
        let row = &src[y * width..(y + 1) * width];
        let at = |x: isize| parts(row[x.clamp(0, width as isize - 1) as usize]);
        let mut sum = [0u32; 4];
        for x in -r..=r {
            for (s, v) in sum.iter_mut().zip(at(x)) {
                *s += v;
            }
        }
        for x in 0..width {
            let [red, green, blue, alpha] = sum;
            let colour = |c: u32| (c + alpha / 2).checked_div(alpha).unwrap_or(0);
            dst[x * height + y] =
                ((alpha + n / 2) / n) << 24 | colour(red) << 16 | colour(green) << 8 | colour(blue);
            let (add, drop) = (at(x as isize + r + 1), at(x as isize - r));
            for (i, s) in sum.iter_mut().enumerate() {
                *s = *s + add[i] - drop[i];
            }
        }
    }
}

/// Blurs in place. Returns false, leaving the pixels alone, for impossible dimensions.
pub fn box_blur(pixels: &mut [u32], width: usize, radius: usize) -> bool {
    if pixels.is_empty() || width == 0 || pixels.len() % width != 0 {
        return false;
    }
    let radius = radius.min(MAX_RADIUS);
    if radius == 0 {
        return true;
    }
    let height = pixels.len() / width;
    let mut other = vec![0; pixels.len()];
    for _ in 0..2 {
        pass(pixels, &mut other, width, height, radius);
        pass(&other, pixels, height, width, radius);
    }
    true
}

/// Replaces the ids of `full` that are in `visible` with `visible`, in its order.
pub fn merge(full: &str, visible: &str) -> String {
    let ids = |list: &'_ str| {
        list.split(',')
            .filter(|id| !id.is_empty())
            .map(String::from)
            .collect::<Vec<_>>()
    };
    let visible = ids(visible);
    let mut next = visible.iter();
    let mut result: Vec<String> = Vec::new();
    for id in ids(full) {
        let id = if visible.contains(&id) {
            next.next().cloned()
        } else {
            Some(id)
        };
        if let Some(id) = id {
            if !result.contains(&id) {
                result.push(id);
            }
        }
    }
    for id in next {
        if !result.contains(id) {
            result.push(id.clone());
        }
    }
    result.join(",")
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_merge(
    mut env: JNIEnv,
    _: JClass,
    full: JString,
    visible: JString,
) -> jstring {
    let result = merge(&read(&mut env, &full), &read(&mut env, &visible));
    write(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_tudorioan1_tvhome_Core_blur(
    env: JNIEnv,
    _: JClass,
    array: jni::objects::JIntArray,
    width: jint,
    radius: jint,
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

    #[test]
    fn hidden_apps_keep_their_places() {
        // B is hidden; C is moved before A.
        assert_eq!(merge("a,b,c,d", "c,a,d"), "c,b,a,d");
        assert_eq!(merge("a,b,a", "a,new"), "a,b,new");
        assert_eq!(merge("", "a,b"), "a,b");
    }

    #[test]
    fn arrange_handles_install_and_uninstall() {
        assert_eq!(arrange("b,gone,b", "a,b,new"), "b,a,new");
    }

    #[test]
    fn blur_rejects_bad_sizes() {
        assert!(!box_blur(&mut [], 1, 3));
        assert!(!box_blur(&mut [0; 4], 0, 3));
        assert!(!box_blur(&mut [0; 5], 2, 3));
        assert!(!box_blur(&mut [0; 2], usize::MAX, 3));
    }

    #[test]
    fn blur_keeps_alpha_and_uniform_images() {
        for colour in [0xFF10_2030u32, 0x8010_2030, 0] {
            for width in [1, 2, 6] {
                let mut image = [colour; 6];
                assert!(box_blur(&mut image, width, usize::MAX));
                assert_eq!(image, [colour; 6]);
            }
        }
        let mut one = [0xFFAB_CDEF];
        assert!(box_blur(&mut one, 1, 0));
        assert_eq!(one, [0xFFAB_CDEF]);
    }

    #[test]
    fn transparent_pixels_do_not_tint_edges() {
        let mut image = [0xFFFF_0000, 0x0000_FF00];
        assert!(box_blur(&mut image, 2, 1));
        for p in image {
            assert_eq!(p & 0x00FF_FFFF, 0x00FF_0000);
            assert!(p >> 24 > 0 && p >> 24 < 255);
        }
    }
}
