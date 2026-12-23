//! What the parsers hand back to Kotlin: one byte array, big-endian as java.nio.ByteBuffer reads
//! by default; a string is its UTF-8 length (u32) and bytes.

pub struct Out(Vec<u8>);

impl Out {
    pub fn new() -> Self {
        Out(Vec::with_capacity(64 * 1024))
    }
    pub fn u32(&mut self, v: u32) {
        self.0.extend_from_slice(&v.to_be_bytes());
    }
    pub fn i64(&mut self, v: i64) {
        self.0.extend_from_slice(&v.to_be_bytes());
    }
    pub fn bytes(&mut self, b: &[u8]) {
        self.u32(b.len() as u32);
        self.0.extend_from_slice(b);
    }
    pub fn str(&mut self, s: &str) {
        self.bytes(s.as_bytes());
    }
    pub fn into_inner(self) -> Vec<u8> {
        self.0
    }
}

impl Default for Out {
    fn default() -> Self {
        Self::new()
    }
}
