fn main() {
    println!("cargo:rerun-if-changed=art/drop.ico");
    #[cfg(windows)]
    {
        let mut r = winresource::WindowsResource::new();
        r.set_icon("art/drop.ico").set("FileDescription", "Neon Tokyo PC").set("ProductName", "Neon Tokyo PC");
        r.compile().expect("the icon");
    }
}
