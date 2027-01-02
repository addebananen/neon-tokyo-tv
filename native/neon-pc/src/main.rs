#![cfg_attr(windows, windows_subsystem = "windows")]
#[cfg(windows)]
mod desk;
#[cfg(windows)]
mod draw;
#[cfg(windows)]
mod talk;

#[cfg(windows)]
fn main() { desk::run() }

#[cfg(not(windows))]
fn main() { eprintln!("Neon Tokyo PC is for Windows; examples/sim.rs stands in for one elsewhere") }
