# ClearShield for Android

ClearShield is an independent Android ad- and tracker-blocking app inspired by the general feature set of AdAway. It is written from scratch and does not copy AdAway source code, branding, or assets.

## Features

- **VPN mode (no root):** uses Android `VpnService` and a private DNS endpoint. The app currently filters IPv4 UDP DNS requests on port 53; it is not a full-device traffic proxy.
- **Root mode:** creates a systemless hosts module at `/data/adb/modules/clearshield_hosts`, compatible with Magisk and KernelSU-style module layouts.
- HTTPS hosts-source downloads, hosts-file and domain-list parsing, merged lists, and an offline fallback list.
- Per-domain block and allow rules. Allow rules override downloaded and custom block entries.
- Local DNS activity history and protection counters.
- Cloudflare and Quad9 upstream DNS choices.
- GitHub Actions workflow for unit tests and debug APK builds.

## Build

Requirements: JDK 17 and Android SDK Platform 36.

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.

## How to use

1. Install the debug APK and open ClearShield.
2. Tap **Update lists** to download the selected hosts sources. A small offline fallback list is bundled.
3. Choose **VPN mode** for a non-root device or **Root mode** for a supported rooted device.
4. Enable protection and grant Android's VPN consent or the root-manager prompt as applicable.
5. Add personal rules in **Rules**. Add, disable, or remove sources in **Sources**.

For root mode, the module is systemless and does not remount or overwrite the read-only system partition. Reboot after applying or removing the module so the hosts overlay can be mounted or removed.

## Known limitations

- VPN mode currently filters **IPv4 UDP DNS on port 53**. TCP DNS and IPv6 packet parsing are not implemented.
- Apps using DNS-over-HTTPS, hard-coded IPs, proxies, or ads served from the same hostname as content may bypass domain-based blocking.
- Android Private DNS may supersede the VPN-provided resolver on some ROMs. Disable Private DNS temporarily when testing if DNS requests do not appear in the activity log.
- Only one Android VPN can be active at a time.
- Root-module and VPN behavior can vary by ROM and root manager. Test on your device before relying on it.

## Privacy

ClearShield includes no analytics, advertising SDKs, or account services. Hosts sources are downloaded from the URLs you enable. In VPN mode, DNS requests are forwarded to the selected resolver (Cloudflare or Quad9); the local activity log remains on-device.

## License

MIT License. See [LICENSE](LICENSE).
