# Set Internet

The network screen the launchers' network button opens, and the same screen as a phone app. Module `set-internet`
(it was `wifi-app`). The app id stays `com.gathin.tvwifi` and the screen stays `.WifiActivity`: the TVs have stored
both (the launcher's `wifi_app` setting, the `pm grant`s, `theme.json`'s folder), so renaming either would orphan them.

## Builds

| Flavour | For | Differences |
|---|---|---|
| `tv` | The TVs, sideloaded | No tile (only the network button opens it), landscape only, not in Recents |
| `phone` | Phones and tablets | A launcher icon (`src/phone/res`), any orientation, listed in Recents |

Both come from the same code; `src/phone/AndroidManifest.xml` holds the whole difference. Both share the app id and are
signed with the Android TV key (`scripts/build.ps1 -Target internet`).

```
set-internet\build\outputs\apk\tv\release\set-internet-tv-release.apk
set-internet\build\outputs\apk\phone\release\set-internet-phone-release.apk
```

## Layouts

The screen picks its layout at run time from the display (`NetRules.compact`), not from the flavour, so a tablet or a TV
running the phone build still gets one that fits:

- **TV**: the original design on a 1920 x 1080 mock, ring on the left, details and networks on the right. Wider or
  taller screens get the mock fitted and centred.
- **One column** (portrait, or less than 480 dp tall): header, ring, details, networks and a 2 x 2 button grid in a
  scrolling column 720 units wide; dialogs span the width and scroll above the keyboard; buttons wrap (`FlowRow`).
  Touch screens get a ripple on every button and row. Turning a phone rebuilds the screen without restarting the app.

Colours, fonts and `theme.json` are the same in both.

## Ethernet

`Connection` reads every network from `ConnectivityManager` (only `ACCESS_NETWORK_STATE`) and picks the one in use with
`NetRules.choose`: Android's default network when it is plainly Wi-Fi or Ethernet, otherwise (a VPN on top, or nothing
default yet) a live cable before Wi-Fi.

- On the cable: the title reads ETHERNET, the ring is full and green with "Ethernet · 1 Gbps" under the status, and the
  details show the cable's IP, gateway and DNS, and the link speed in place of the Wi-Fi rate.
- The **Ethernet row** heads My networks whenever the device has a port (a live Ethernet network, the system's
  `android.hardware.ethernet` flag, or `eth0`/`eth1` in `/sys/class/net`): CONNECTED, CONNECTED · NOT IN USE (Wi-Fi is
  the default), or NO CABLE. Its card shows the addresses, DHCP or static (Android 11+), link speed, port and MAC address
  where Android allows reading them, and opens Android's network settings for the IP and proxy settings.
- Statistics: on the cable with Wi-Fi idle the graph says there is no radio signal to chart; Link speed is the cable's,
  Channel reads Wired. The speed test runs over whichever link is in use.
- A cable plugged in or pulled shows within a moment (a network callback), not only on the one-second tick.

Nothing on the Ethernet card can cut the connection: Android gives apps no way to switch Ethernet off, and the
project's rule is never to disconnect a device driven over ADB.

## Wi-Fi on Android 10 and later

Android 10 took away the calls the TV build relies on (`addNetwork`, `enableNetwork`, `disconnect`, `setWifiEnabled`,
`getConfiguredNetworks`). On those devices (`WifiActivity.modern()`):

| Action | Android 9 and older (the TVs) | Android 10+ |
|---|---|---|
| Add / change password | Saved and joined by the app | Android 11+: Android's own "Save this network?" dialog. Android 10: a network suggestion, joined when Android sees fit |
| Connect, Disconnect, Wi-Fi on/off | Done by the app | Android's Wi-Fi panel slides up |
| My networks | Every saved network | The connected one and those added here (Android hides the rest) |
| Forget | Removed by the app | Removed from the list; Android's Wi-Fi settings open to delete the saved password |
| WPA3-only networks | Refused (Android 9 cannot join them) | Joined |
| Reconnect / Disconnect in More | Shown | Hidden (the Wi-Fi panel does both) |

A phone asks once for location access, which Android needs before it shows the network's name and nearby networks.
Without `WRITE_SECURE_SETTINGS` (only adb can grant it) the app cannot switch location on for a scan, so the Add
network box offers a Location settings button instead.

## Tests

- `src/test/.../NetRulesTest.java`: choosing the link, Ethernet speed and MAC parsing, layout choice and scale
  (`.\scripts\build.ps1 -Target internet -Check`).
- `tests/unit/test_project_layout.py`: ids unchanged, the TV build has no tile, the phone build has an icon.
- `tests/device/fulltest.py` covers the TV build on the TVs. The phone build has no device test yet.
