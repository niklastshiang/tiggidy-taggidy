# Spike network-permission: can an app tell that its Network permission is off?

Question: on GrapheneOS the user can switch off an app's "Network" permission (it is
`android.permission.INTERNET`). The main app found that `checkSelfPermission(INTERNET)` still answers
GRANTED when it is off. How can an app tell, without sending traffic, that the permission is off?

The throwaway app shows these probes, each on its own line under the current time. All run on a
background thread, each catches its own exception, and none sends traffic to the internet. Each refresh
is also logged with tag `NetProbe`.

1. `checkSelfPermission(INTERNET)` and `packageManager.checkPermission(INTERNET, packageName)`.
2. `ConnectivityManager.activeNetwork`, and for it the capabilities and the link interface name.
3. `ConnectivityManager.restrictBackgroundStatus`.
4. The last 5 events of a default-network callback registered in `onCreate`: `onAvailable`, `onLost`,
   `onCapabilitiesChanged` (NOT_METERED and VALIDATED only), `onBlockedStatusChanged`.
5. `DatagramSocket()` created and closed at once (binds a local socket, no traffic).
6. `Os.socket(AF_INET, SOCK_DGRAM, 0)` then `Os.close` (ok or the errno name).
7. `InetAddress.getByName("localhost")` (local).

With the permission off, expect 5 and 6 to fail with `EACCES` ("Permission denied").

## Steps

1. Build: `./gradlew -p spikes/network-permission :app:assembleDebug` (repo root, in the toolbox
   container, `source scripts/env.sh` first). Install `spikes/network-permission/app/build/outputs/apk/debug/app-debug.apk`.
2. Open the app and press "Refresh". Note the output (permission on, Wi-Fi on).
3. Settings -> Apps -> the app -> Permissions -> Network: switch it off. Return to the app, press
   "Refresh". Note the output.
4. Switch the permission on again, return, press "Refresh".
5. Repeat steps 2-4 with Wi-Fi off.

Record the outcome in `RESULTS.md`.
