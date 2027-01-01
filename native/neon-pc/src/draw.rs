//! The window's picture, pixel by pixel: night, the drop, a pair of soft buttons. Only the letters
//! are Windows' own. So it looks the same on every PC, and its edges are smooth.
pub const DROP: &[u8] = include_bytes!("../art/drop.bgra");
pub const SIDE: usize = 384;

/// What its eyes say; where it looks, from -1 to 1 across and down.
#[derive(Clone, Copy)]
pub enum Look { At(f32, f32), Glad, Shut }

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

/// Between its four neighbours, so an edge is as smooth drawn large as small.
fn between(x: f32, y: f32) -> [f32; 4] {
    let (x, y) = ((x - 0.5).clamp(0., SIDE as f32 - 1.001), (y - 0.5).clamp(0., SIDE as f32 - 1.001)); let (i, j) = (x as usize, y as usize); let (u, v) = (x - i as f32, y - j as f32);
    let p = |i: usize, j: usize, c: usize| DROP[(j.min(SIDE - 1) * SIDE + i.min(SIDE - 1)) * 4 + c] as f32;
    std::array::from_fn(|c| (p(i, j, c) * (1. - u) + p(i + 1, j, c) * u) * (1. - v) + (p(i, j + 1, c) * (1. - u) + p(i + 1, j + 1, c) * u) * v)
}

/// How far from a line from [a] to [b].
fn line(p: (f32, f32), a: (f32, f32), b: (f32, f32)) -> f32 {
    let (dx, dy) = (b.0 - a.0, b.1 - a.1); let t = (((p.0 - a.0) * dx + (p.1 - a.1) * dy) / (dx * dx + dy * dy).max(1e-6)).clamp(0., 1.);
    ((p.0 - a.0 - t * dx).powi(2) + (p.1 - a.1 - t * dy).powi(2)).sqrt()
}

/// How much of an eye is at a point (as the TV draws them: Buddy.eyes), [k] of its pixels to one of the screen's.
fn eye(x: f32, y: f32, k: f32, look: Look) -> f32 {
    const R: f32 = 162.; let (mx, my) = (SIDE as f32 / 2., SIDE as f32 / 2. + 7.5); let mut most = 0f32;
    for s in [-1f32, 1.] {
        let (lx, ly) = if let Look::At(a, b) = look { (a, b) } else { (0., 0.) }; let away = 1. - 0.28 * lx.abs() * if s * lx > 0. { 1. } else { 0.25 };
        let (ex, ey) = (mx + R * (s * 0.30 * away + lx * 0.34), my + R * (0.02 + if s > 0. { 0.028 } else { 0. } + ly * 0.30));
        let d = match look {
            Look::At(..) => line((x, y), (ex, ey - R * 0.178), (ex, ey + R * 0.178)) - R * 0.1075 * away,
            _ => { let on = |u: f32| if let Look::Glad = look { (ex + u * 0.165 * R, ey + R * (0.065 - 0.115 * (u * std::f32::consts::FRAC_PI_2).cos())) } else { (ex + u * 0.125 * R, ey + R * 0.035 * (1. - u * u)) };
                (0..8).map(|i| line((x, y), on(-1. + i as f32 / 4.), on(-0.75 + i as f32 / 4.))).fold(f32::MAX, f32::min) - R * if let Look::Glad = look { 0.0575 } else { 0.044 } }
        };
        most = most.max((0.5 - d / k.max(0.5)).clamp(0., 1.)).max((1. - d.max(0.) / (R * 0.14)).clamp(0., 1.).powi(2) * 0.30);
    }
    most
}

/// The picture's colour round a point, taken over as much of it as one pixel covers.
fn at(x: f32, y: f32, k: f32, look: Look) -> (f32, f32, f32, f32) {
    let n = k.ceil().max(1.) as usize; let mut s = [0f32; 4];
    for j in 0..n { for i in 0..n { let o = |i: usize| ((i as f32 + 0.5) / n as f32 - 0.5) * k; let q = between(x + o(i), y + o(j)); for c in 0..4 { s[c] += q[c] / (n * n) as f32; } } }
    let e = eye(x, y, k, look); for v in &mut s { *v += (255. - *v) * e; }
    (s[0], s[1], s[2], s[3])
}

/// The drop as an icon's pixels, [n] wide (premultiplied BGRA).
pub fn icon(n: usize) -> Vec<u8> { let k = SIDE as f32 / n as f32; let mut o = Vec::with_capacity(n * n * 4); for j in 0..n { for i in 0..n { let (b, g, r, a) = at((i as f32 + 0.5) * k, (j as f32 + 0.5) * k, k, Look::At(0., 0.)); o.extend([b as u8, g as u8, r as u8, a as u8]); } } o }
