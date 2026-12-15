# Experimental NCM configuration overlay

Status: built and APK signature/resource checks passed; **not installed or tested
on the phone**. Intended only for the inspected Pixel Experience Plus Android 13
build for `spes`. This is not an Android 17 configuration or a MirrorLink client.

## Evidence from the installed package

The target is `com.android.networkstack.tethering`, from
`/apex/com.android.tethering/priv-app/TetheringNext@TQ3A.230805.001/TetheringNext.apk`.
Its compiled resources contain:

- `config_tether_ncm_regexs`: empty.
- `config_tether_usb_regexs`: `usb\d`, `rndis\d`.
- `config_tether_usb_functions`: 0, corresponding to the observed RNDIS default.

`aapt2 dump overlayable` on that installed APK reports target overlayable
`TetheringConfig`, with policy `product|system|vendor` for both interface arrays.
No public or user-installed overlay policy is provided. `cmd overlay fabricate`
also requires root on this OS. The already-enabled NetworkStackOverlay targets a
different package and only changes DHCP hostname behavior; toggling it would
not repair this setting.

## Proposed resource changes

Reserve `usb[0-9]+` and `ncm[0-9]+` for NCM and restrict ordinary USB tethering
matching to `rndis[0-9]+`. This avoids overlapping USB/NCM classifications:
the installed implementation checks ordinary USB before NCM. Disassembly of
the pulled package's `Tethering.ifaceNameToType` confirms `isUsb` returns type 1
before `isNcm` returns type 4. The inspection extract is retained locally in
`build/rom-inspection/ifaceNameToType.txt`.

**Tradeoff:** ordinary RNDIS USB tethering that uses `usb0` would stop matching
while this overlay is active. This is a temporary lab configuration, not a
production fix. It does not alter MTP, ADB, Wi-Fi, USB function selection, boot
images, forwarding defaults or certificate checks. Actual runtime effects still
need validation. A production design should use a distinct NCM interface name
or integrate mode-aware interface handling in the ROM.

## Build and inspect

```sh
python3 tools/build_ncm_overlay.py
```

Output: `build/ncm-overlay/mirrorlink-ncm-overlay.apk`. The artifact contains
resources only, no executable application code, and uses the lab debug key.

## Activation gate

A regular `adb install` cannot give this APK the required system-partition
overlay policy. Do not use the normal app installer as an activation test.
Activation requires a controlled ROM integration or a verified systemless
mechanism with appropriate privileges. The connected phone currently has no
working `su`; no such mechanism has been established.

The bootloader has now been independently verified as unlocked using fastboot;
see ../../BOOTLOADER-CHECK.md. Obtain the exact matching ROM artifacts before
selecting an installation method. Do not pick a boot image from a different release, and
do not assume that another device's root instructions apply. No bootloader
unlock, partition write, Magisk installation or overlay activation was performed.
A read-only bootloader check and return to Android were performed later.

When a supported activation path is available, validate overlay mapping and
effective arrays first, then request **local-only** NCM and test DHCP/IP and
TCP/UDP over the cable. Disable and remove the lab overlay using the same
mechanism to restore the original arrays, then verify ordinary USB operation.
Do not add boot-time activation before manual testing passes.

## Sources

- [AOSP overlay policy](https://android.googlesource.com/platform/frameworks/base.git/+/2f3b72b8efc65769ff44387fbbc14354fcee0f8e/packages/Tethering/res/values/overlayable.xml)
- [AOSP interface classification](https://android.googlesource.com/platform/packages/modules/Connectivity/+/aa44ef3b2f71901c2fecff6d09dc81da80fa1533/Tethering/src/com/android/networkstack/tethering/Tethering.java)

The policy, arrays and classification order above were checked against the
installed APK. Behavior with this overlay activated remains untested.
