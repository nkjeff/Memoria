# Memoria

Android 15 local notes with Bluetooth Classic peer-to-peer sync.

## Build
GitHub Actions builds a debug APK on every push and on manual dispatch. Open **Actions → Android APK**, then download the **Memoria-debug-apk** artifact.

## Bluetooth sync
1. Install the APK on both Android phones.
2. Turn on Bluetooth and pair the phones in Android Settings.
3. Open Memoria on the receiving phone, choose **蓝牙同步 → 等待另一台手机连接**.
4. On the sending phone, choose **蓝牙同步** and select the paired receiving phone.

Sync merges notes by ID and keeps the latest updated version. Sync is foreground-only; keep both phones and the app open during transfer.
