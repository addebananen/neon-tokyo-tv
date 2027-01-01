//! The drop's looks as a picture (raw 32 bit), for looking at without Windows: looks OUT
#[path = "../src/draw.rs"]
#[allow(dead_code)]
mod draw;
fn main() {
    let (w, h) = (1500usize, 400usize); let mut px = vec![0u32; w * h];
    { let mut s = draw::Sheet { px: &mut px, w, h }; s.night((750., 200.), 700.); for (i, l) in [draw::Look::At(0.85, -0.12), draw::Look::At(0., 0.85), draw::Look::At(0., -0.75), draw::Look::Glad, draw::Look::Shut].into_iter().enumerate() { s.drop(150. + 300. * i as f32, 140., 258., l); s.drop(150. + 300. * i as f32, 340., 48., l); } }
    std::fs::write(std::env::args().nth(1).unwrap(), px.iter().flat_map(|p| (p | 0xff00_0000).to_le_bytes()).collect::<Vec<u8>>()).unwrap();
}
