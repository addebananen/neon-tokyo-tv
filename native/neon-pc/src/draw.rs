//! The window's picture, pixel by pixel: night, the drop, a pair of soft buttons. Only the letters
//! are Windows' own. So it looks the same on every PC, and its edges are smooth.
/// Bluey as the TV draws him: the whole of him looking ahead, then his face alone as it is in each other [Look].
pub const DROP: &[u8] = include_bytes!("../art/drop.bgra");
pub const SIDE: usize = 384;
/// Where the face is in the picture: from the left, from the top, its width and its height.
const FACE: [usize; 4] = [52, 156, 280, 163];

/// What his face says, in the picture's order.
#[derive(Clone, Copy, PartialEq)]
pub enum Look { Ahead, Left, Right, Down, Up, Glad, Shut }

pub struct Sheet<'a> { pub px: &'a mut [u32], pub w: usize, pub h: usize }

fn mix(a: u32, b: (f32, f32, f32), k: f32) -> u32 {
    let c = |s: u32, v: f32| { let o = (a >> s & 255) as f32; (o + (v - o) * k).round().clamp(0., 255.) as u32 };
    c(16, b.0) << 16 | c(8, b.1) << 8 | c(0, b.2)
}

impl Sheet<'_> {
    /// Night above, a little lighter where the drop hangs.
    pub fn night(&mut self, glow: (f32, f32), r: f32) {
        for y in 0..self.h { for x in 0..self.w {
            let v = y as f32 / self.h as f32; let d = (((x as f32 - glow.0).powi(2) + (y as f32 - glow.1).powi(2)).sqrt() / r).min(1.); let g = (1. - d).powi(2);
            // (a grain finer than one step of colour, or the night has rings in it)
            let n = ((x as u32).wrapping_mul(1103515245).wrapping_add((y as u32).wrapping_mul(2654435761)) >> 24) as f32 / 255. - 0.5;
            let c = |a: f32, b: f32, l: f32| (a + (b - a) * v + l * g + n).clamp(0., 255.) as u32;
            self.px[y * self.w + x] = c(13., 7., 22.) << 16 | c(24., 12., 62.) << 8 | c(50., 28., 120.);
        } }
    }
    pub fn pill(&mut self, x: f32, y: f32, w: f32, h: f32, col: (f32, f32, f32), al: f32) {
        let r = h / 2.;
        for j in (y as usize).saturating_sub(1)..((y + h) as usize + 2).min(self.h) { for i in (x as usize).saturating_sub(1)..((x + w) as usize + 2).min(self.w) {
            let (px, py) = (i as f32 + 0.5, j as f32 + 0.5); let cx = px.clamp(x + r, x + w - r); let d = ((px - cx).powi(2) + (py - y - r).powi(2)).sqrt() - r;
            let k = (0.5 - d).clamp(0., 1.) * al; if k > 0. { let p = &mut self.px[j * self.w + i]; *p = mix(*p, col, k); }
        } }
    }
    /// The drop, [side] wide with its middle at [cx],[cy].
    pub fn drop(&mut self, cx: f32, cy: f32, side: f32, look: Look) {
        let k = SIDE as f32 / side;
        for j in (cy - side / 2.).max(0.) as usize..((cy + side / 2.) as usize).min(self.h) { for i in (cx - side / 2.).max(0.) as usize..((cx + side / 2.) as usize).min(self.w) {
            let (b, g, r, a) = at((i as f32 + 0.5 - cx + side / 2.) * k, (j as f32 + 0.5 - cy + side / 2.) * k, k, look);
            let p = &mut self.px[j * self.w + i]; let o = 1. - a / 255.; let f = |s: u32, v: f32| (((*p >> s & 255) as f32 * o + v).clamp(0., 255.)) as u32;
            *p = f(16, r) << 16 | f(8, g) << 8 | f(0, b);
        } }
    }
}

/// One part of one of the picture's own pixels, with the face that is on.
fn dot(i: usize, j: usize, c: usize, look: Look) -> f32 {
    let (i, j) = (i.min(SIDE - 1), j.min(SIDE - 1)); let [x, y, w, h] = FACE;
    if look != Look::Ahead && i >= x && i < x + w && j >= y && j < y + h { return DROP[(SIDE * SIDE + (look as usize - 1) * w * h + (j - y) * w + i - x) * 4 + c] as f32; }
    DROP[(j * SIDE + i) * 4 + c] as f32
}

/// Between its four neighbours, so an edge is as smooth drawn large as small.
fn between(x: f32, y: f32, look: Look) -> [f32; 4] {
    let (x, y) = ((x - 0.5).clamp(0., SIDE as f32 - 1.001), (y - 0.5).clamp(0., SIDE as f32 - 1.001)); let (i, j) = (x as usize, y as usize); let (u, v) = (x - i as f32, y - j as f32);
    std::array::from_fn(|c| (dot(i, j, c, look) * (1. - u) + dot(i + 1, j, c, look) * u) * (1. - v) + (dot(i, j + 1, c, look) * (1. - u) + dot(i + 1, j + 1, c, look) * u) * v)
}

/// The picture's colour round a point, taken over as much of it as one pixel covers.
fn at(x: f32, y: f32, k: f32, look: Look) -> (f32, f32, f32, f32) {
    let n = k.ceil().max(1.) as usize; let mut s = [0f32; 4];
    for j in 0..n { for i in 0..n { let o = |i: usize| ((i as f32 + 0.5) / n as f32 - 0.5) * k; let q = between(x + o(i), y + o(j), look); for c in 0..4 { s[c] += q[c] / (n * n) as f32; } } }
    (s[0], s[1], s[2], s[3])
}

/// The drop as an icon's pixels, [n] wide (premultiplied BGRA).
pub fn icon(n: usize) -> Vec<u8> { let k = SIDE as f32 / n as f32; let mut o = Vec::with_capacity(n * n * 4); for j in 0..n { for i in 0..n { let (b, g, r, a) = at((i as f32 + 0.5) * k, (j as f32 + 0.5) * k, k, Look::Ahead); o.extend([b as u8, g as u8, r as u8, a as u8]); } } o }
