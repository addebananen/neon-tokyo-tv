//! Neon Tokyo on the PC. It starts with Windows, lies still beside the clock, finds the games that
//! are installed and calls the owner's own TV: then the TV knows the PC is awake, and a game asked
//! for there starts here. The PC calls, never the TV, so nothing is opened in Windows' firewall and
//! no port here listens to anyone. The TV is let in once, by six digits that both screens show
//! ([link]); everything after that is encrypted with a key only those two have.
pub mod games;
pub mod link;
