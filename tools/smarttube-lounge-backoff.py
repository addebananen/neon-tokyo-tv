#!/usr/bin/env python3
"""Neon Tokyo's change to SmartTube's LoungeService: the listening loop waits before it asks again
after a failure (2 s, doubling to a minute; back to 2 s once a session has lasted). Upstream asks
again at once on any error, so with the network down (no route, no DNS) the loop spins a CPU core.
Run by tools/sync-smarttube.sh after each copy; does nothing when the change is already there."""
import sys
from pathlib import Path

root = Path(sys.argv[1] if len(sys.argv) > 1 else "third_party/smarttube")
p = root / "youtubeapi/src/main/java/com/liskovsoft/youtubeapi/lounge/LoungeService.java"
raw = p.read_bytes().decode("utf-8")
crlf = "\r\n" in raw
s = raw.replace("\r\n", "\n")
if "retryWaitMs" in s:
    sys.exit(0)
old = """    public void startListening(OnCommand callback) {
        // It's common to stream to be interrupted multiple times
        while (true) {
            try {
                initConstants();
                startListeningInt(callback);
                Thread.sleep(3_000); // fix too frequent request
            } catch (SocketTimeoutException e) {
                Log.e(TAG, "Connection hanged. Reconnecting...");
            } catch (InterruptedIOException e) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.");
                break;
            } catch (InterruptedException e) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.");
                break;
            } catch (NullPointerException e) {
                Log.e(TAG, "Oops. Stopping. Got NPE.");
                e.printStackTrace();
                break;
            } catch (Exception e) {
                Log.e(TAG, e.getMessage());
                // Continue to listen whichever is happening.
            }
        }
    }"""
new = """    public void startListening(OnCommand callback) {
        // It's common to stream to be interrupted multiple times
        // Neon Tokyo: a failure waits before the next ask (2 s, doubling to a minute), so a box with
        // no network doesn't spin the loop; a session that lasted starts the wait over
        long retryWaitMs = 2_000;
        while (true) {
            long began = System.currentTimeMillis();
            try {
                initConstants();
                startListeningInt(callback);
                Thread.sleep(3_000); // fix too frequent request
                retryWaitMs = 2_000;
                continue;
            } catch (SocketTimeoutException e) {
                Log.e(TAG, "Connection hanged. Reconnecting...");
            } catch (InterruptedIOException e) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.");
                break;
            } catch (InterruptedException e) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.");
                break;
            } catch (NullPointerException e) {
                Log.e(TAG, "Oops. Stopping. Got NPE.");
                e.printStackTrace();
                break;
            } catch (Exception e) {
                Log.e(TAG, e.getMessage());
                // Continue to listen whichever is happening.
            }
            if (System.currentTimeMillis() - began > 60_000) {
                retryWaitMs = 2_000;
            }
            try {
                Thread.sleep(retryWaitMs);
            } catch (InterruptedException e) {
                Log.e(TAG, "Oops. Stopping. Listening thread interrupted.");
                break;
            }
            retryWaitMs = Math.min(retryWaitMs * 2, 60_000);
        }
    }"""
if old not in s:
    sys.exit("LoungeService changed upstream: the listening backoff no longer fits")
s = s.replace(old, new, 1)
p.write_bytes((s.replace("\n", "\r\n") if crlf else s).encode("utf-8"))
