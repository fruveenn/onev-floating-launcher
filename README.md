<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/fruveenn/fruveenn/main/assets/onev-lockup-white.png" />
    <img src="https://raw.githubusercontent.com/fruveenn/fruveenn/main/assets/onev-lockup-dark.png" alt="OneV" width="260" />
  </picture>
</p>

# OneV — Floating Sidebar Launcher

Aplikasi Android native (Kotlin + Jetpack Compose) dengan **core engine Rust**
untuk launcher sidebar mengambang. Package: `com.onev.app.window`, minSdk 26,
target/compile SDK 35.

UI monokrom minimal: hitam/putih/grayscale, tanpa gradien, tanpa emoji, tanpa
warna aksen.

## Fitur

- **Edge handle** baru di tepi kiri atau kanan: bar vertikal membulat 80–110dp
  tinggi dan 4–6dp lebar, abu-abu gelap netral dan sedikit transparan; 4–6dp
  lebar, 80–110dp tinggi. Swipe menarik dock, tap membuka dock; ada haptik halus.
  Posisi vertikal, lebar, tinggi, dan opacity dapat diatur.
- **Compact application dock** mengambang dekat tepi aktif: lebar 76–88dp
  (default 80dp), hanya ikon asli `PackageManager` yang dapat di-scroll,
  selected state halus untuk app terakhir diluncurkan, tanpa label default
  (tekan lama menampilkan nama). Latar hitam dengan border tipis.
- **Expanded application browser**: tombol pencarian di dock membuka browser
  penuh dengan pencarian fuzzy, app terpasang (dari `PackageManager`), pin/favorit,
  urutan kustom, dan bagian recent. Memilih app menutup dock otomatis dan
  mengembalikan handle.
- **Floating launcher panel milik OneV**: maksimal 3 panel overlay; bisa
  dipindahkan (drag header), di-resize (drag sudut kanan bawah), di-minimize
  menjadi pill, di-restore, dan ditutup. Tiap panel punya query pencarian sendiri.
- **Mode peluncuran aplikasi** (pilihan persisten di Settings > Jendela
  mengambang): Otomatis, Utamakan jendela mengambang, Utamakan layar terbagi,
  Selalu buka normal. Prioritas Otomatis: freeform (hanya bila sistem
  melaporkan `FEATURE_FREEFORM_WINDOW_MANAGEMENT`) -> layar terbagi ->
  layar penuh.
- **Freeform untuk app lain** (opsional): mengirim bounds tervalidasi lewat API
  publik `ActivityOptions.setLaunchBounds` dengan `NEW_TASK` +
  `MULTIPLE_TASK` agar task lama tidak dipakai ulang, termasuk ketika fitur
  freeform tidak dilaporkan (umum di Android 11/OEM yang mengaktifkan freeform
  via Developer options). Bounds dihitung Rust dari area kerja (layar minus
  inset status/navigation bar), lalu divalidasi ulang di Kotlin (positif dan di
  dalam area kerja). Kegagalan memunculkan fallback layar terbagi lalu layar
  penuh; OneV tidak pernah mengklaim sukses freeform tanpa verifikasi.
- **Layar terbagi sebagai fallback**: `FLAG_ACTIVITY_LAUNCH_ADJACENT` dengan
  `NEW_TASK` + `MULTIPLE_TASK`, hanya saat API >= 24 dan bukan perangkat
  low-RAM. Ini tetap permintaan; Android 11/XOS dapat mengabaikannya saat
  pemanggil adalah overlay service, dan OneV melaporkan hasilnya secara jujur.
- **WRITE_SECURE_SETTINGS (opsional, ADB)**: status izin dideteksi runtime,
  perintah ADB dapat disalin, dan dua kunci AOSP terdokumentasi
  (`enable_freeform_support`, `force_resizable_activities`) hanya diubah jika
  sudah ada di ROM, dengan nilai asli disimpan dan tombol pemulihan eksplisit.
  Izin ini tidak otomatis mengaktifkan freeform.
- **Lokalisasi penuh**: default Bahasa Indonesia (resource `values/`), English
  tersedia di `values-en/`; pilihan bahasa di Settings tersimpan di config Rust
  dan berlaku langsung tanpa reinstall.
- **About**: `OneV`, `Floating Window Manager`,
  `Copyright © 2026 OneV. All rights reserved.`, `Installed by fruv3nnn`.
- **8 layar utama**: Dashboard, Installed apps, Favorites, Settings hub,
  Floating windows, Appearance, Permissions & compatibility, About.
- **Permissions & compatibility**: selain izin overlay/notifikasi/baterai/boot,
  layar menampilkan diagnostik perangkat aktual (versi Android, produsen, model,
  level API, fitur freeform sistem, Picture-in-Picture, low-RAM, opsi pengembang
  freeform/force-resizable bila dapat dibaca, status izin, dan status layanan
  foreground) tanpa nilai hardcode. Semua navigasi ke layar Settings sistem
  melewati `SafeLaunch` (cek `resolveActivity`, fallback berurutan ke detail
  aplikasi lalu Settings utama, menangkap exception dan mencatat log) sehingga
  intent yang tidak tersedia di OEM tidak membuat aplikasi crash.
- **Persistensi** di DataStore Preferences sebagai satu dokumen JSON
  `core_state_v1` yang dimiliki engine Rust (config, favorites, custom order,
  usage).
- **Foreground service** bertipe `specialUse` dengan notifikasi low-priority
  dan aksi Stop; service berhenti sendiri bila izin overlay dicabut
  (`AppOpsManager.startWatchingMode`). Boot receiver opsional mengikuti setelan
  `launchOnBoot`.

## Arsitektur

```
app/                        Kotlin + Jetpack Compose (platform shell)
  core/                     JNI bridge, model snapshot, EngineRepository
  data/                     SettingsStore (DataStore), AppCatalog, AppIcons, display metrics
  sidebar/                  SidebarRuntime, SidebarController, HandleContent
  floating/                 FloatingPanelHost, AppLauncher, LaunchPolicy, FreeformSupport, DeviceDiagnostics
  launcher/                 CompactDock, LauncherPanel (browser & floating panel)
  i18n/                     LocaleManager + ProvideLocalizedContext
  permissions/              PermissionManager, SafeLaunch, SecureSettings
  services/                 SidebarService (FGS), BootReceiver
  ui/                       theme, components, screens, AppRoot
rust/onev-core/             Core engine Rust (cdylib libonev_core.so)
  config.rs                 Konfigurasi + validasi/clamp
  sidebar.rs                State machine sidebar/drawer
  launcher.rs               Katalog, search ranking, favorites, order, usage, query per panel
  windows.rs                Geometri handle, drawer, display, floating panels
  engine.rs                 Dispatcher perintah JSON + snapshot JSON
  jni_bridge.rs             Simbol JNI untuk NativeCore
```

- **Rust adalah satu-satunya sumber kebenaran bisnis.** Semua perubahan dari UI
  dikirim sebagai perintah JSON (`op`) ke engine; UI hanya merender snapshot
  immutable yang dikembalikan.
- **Kotlin adalah lapisan platform**: WindowManager overlay, PackageManager,
  Activity launching, permission, notifikasi, dan Compose.
- Setiap `NativeCore.dispatch` mengembalikan snapshot JSON lengkap; error
  dikembalikan sebagai field `error` di snapshot, bukan panic/exception.
- Library native dikompilasi untuk `arm64-v8a`, `armeabi-v7a`, dan `x86_64`.

## Build

Prasyarat: JDK 17, Android SDK (platform 35, build-tools 35.0.0, NDK
27.2.12479018), Rust dengan target `aarch64-linux-android`,
`armv7-linux-androideabi`, `x86_64-linux-android`.

```bash
export JAVA_HOME="$HOME/toolchain/jdk"
export PATH="$JAVA_HOME/bin:$HOME/.cargo/bin:$HOME/toolchain/gradle-8.11.1/bin:$PATH"
cd /home/onev/onev
./gradlew :app:assembleDebug
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk` (sudah ditandatangani
dengan debug keystore, siap di-install via `adb install`).

Task Gradle `buildRustAndroid` menjalankan `cargo build --release --lib` untuk
ketiga target dengan linker NDK, lalu `syncRustJniLibs` menyalin `.so` ke jniLibs
sebelum `preBuild`.

### Test & lint

```bash
# Unit test Rust
cd /home/onev/onev
cargo test --manifest-path rust/onev-core/Cargo.toml

# Unit test JVM + lint
cd /home/onev/onev
./gradlew :app:testDebugUnitTest :app:lintDebug
```

## Batasan yang jujur

- **Freeform bukan jaminan.** OneV tidak dapat memindahkan, mengubah ukuran,
  atau menutup jendela aplikasi lain dengan API publik. Kontrol freeform
  disediakan oleh sistem bila perangkat mendukung; banyak OEM tidak
  melaporkan atau mengabaikan permintaan bounds. `setLaunchBounds` yang
  berhasil dipanggil bukan bukti jendela freeform muncul.
- **Layar terbagi juga permintaan.** Tidak ada API publik untuk memverifikasi
  split-screen. `LAUNCH_ADJACENT` umumnya hanya dihormati bila pemanggil sudah
  berada di multi-window; dari overlay service Android sering membuka aplikasi
  layar penuh. Deteksi split-screen adalah perkiraan dari API >= 24 dan status
  low-RAM karena Android tidak menyediakan feature flag publik untuknya.
- **WRITE_SECURE_SETTINGS tidak dapat diberikan aplikasi sendiri.** Hanya ADB
  atau Wireless Debugging yang dapat memberikannya. Izin ini tidak menjamin
  freeform dan tidak membuat kunci setelan yang tidak ada di ROM; perilaku
  kunci AOSP dapat berbeda antar produsen. OneV hanya menulis saat pengguna
  menekan tombol eksplisit dan menyimpan nilai asli untuk pemulihan.
- **Floating window yang dikelola penuh adalah panel milik OneV sendiri**, bukan
  jendela aplikasi lain. Menutup panel tidak menghentikan app yang diluncurkan
  darinya.
- **Background tidak dijamin permanen.** Service adalah foreground service
  biasa; penghemat baterai dan task manager manufaktur dapat menghentikannya.
  Tidak ada root, hidden API, accessibility service, atau shell command.
- **Status izin overlay dapat dicabut kapan saja**; OneV mendeteksinya dan
  menghentikan sidebar.
- **Verifikasi dilakukan tanpa perangkat/emulator**: unit test Rust (61),
  unit test JVM (39: decoder JSON, kebijakan freeform/split/bounds/flags,
  diagnostik perangkat, keamanan setelan ADB, locale, fallback peluncuran
  Settings), kompilasi Kotlin + Rust NDK, Android Lint (0 error), dan verifikasi
  isi APK (tiga ABI + simbol JNI, resource `id`/`en`). Pengujian runtime
  freeform/split di perangkat fisik/emulator belum dilakukan di lingkungan
  build ini; pada Infinix Hot 11 Play / Android 11 / XOS, freeform hanya dapat
  berfungsi bila build/Opsi pengembang perangkat benar-benar menyediakan
  freeform dan tidak dapat diklaim tanpa uji fisik.

## Perintah ADB opsional

Hanya diperlukan bila pengguna ingin mencoba mengaktifkan setelan freeform
AOSP yang sudah ada di ROM melalui OneV. Perintah dijalankan manual dari
komputer atau Wireless Debugging:

```bash
adb shell pm grant com.onev.app.window android.permission.WRITE_SECURE_SETTINGS
```

Untuk mengembalikan izin:

```bash
adb shell pm revoke com.onev.app.window android.permission.WRITE_SECURE_SETTINGS
```
