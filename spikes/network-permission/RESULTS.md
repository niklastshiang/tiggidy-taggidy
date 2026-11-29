# Spike network-permission: can an app see that GrapheneOS's Network permission is off?

Run on 2026-11-29 on the owner's Pixel 9 Pro XL, Android 17, GrapheneOS build 2026111801, on
Wi-Fi, with the throwaway app in this folder (`adb logcat -s NetProbe:I`). The permission was
switched with `adb shell pm grant|revoke … android.permission.INTERNET`, which is the Settings
switch (Settings → the app → Permissions → Network).

| Probe | Network on | Network off |
|---|---|---|
| 1a `checkSelfPermission(INTERNET)` | GRANTED | **GRANTED** |
| 1b `packageManager.checkPermission(INTERNET, …)` | GRANTED | **GRANTED** |
| 2a `ConnectivityManager.activeNetwork` | 100 (Wi-Fi, NOT_METERED, VALIDATED) | null |
| 3 `restrictBackgroundStatus` | DISABLED | DISABLED |
| 4 default network callback | onAvailable, onCapabilitiesChanged, onBlockedStatusChanged(blocked=false) | no event at all |
| 5 `DatagramSocket()` | ok | `SocketException: socket failed: EPERM (Operation not permitted)` |
| 6 `Os.socket(AF_INET, SOCK_DGRAM, 0)` | ok | `ErrnoException EPERM (1)` |
| 7 `InetAddress.getByName("localhost")` | 127.0.0.1 | 127.0.0.1 |

## Answer

GrapheneOS hides the switch from the permission APIs (1a, 1b say GRANTED either way). Creating an
inet socket (5, 6) is the clear signal: it fails with `EPERM` exactly when the Network permission
is off. It is a local system call that sends nothing. `activeNetwork == null` (2a) also changes,
but it is null as well when the phone is simply offline, so it cannot tell the two apart.

Not tested: the socket probe with the permission on and no Wi-Fi or mobile data (expected ok,
since creating a socket does not need a connection).

What follows for `library`: the setup's INTERNET row and the job's permission check read the
Network permission by creating and closing an `AF_INET` datagram socket (`Os.socket`), EPERM or
EACCES meaning "off".

The app was uninstalled after the run.
