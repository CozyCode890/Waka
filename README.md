# Waka

Một vỏ desktop hình dáng VS Code đặt lên chính các thuật toán của Weka.

> **Trạng thái: bản v1 — hoàn tất các stage S01–S06.** Đã có đủ vỏ ứng dụng (`core/`, `app/`, `dist/`),
> bộ sửa tham số, 6 tab tác vụ Explorer, subprocess Cancel, lịch sử chạy bền vững, trình quản lý gói
> Weka, màn hình About, kiểm tra cập nhật GitHub Releases và installer Inno Setup 7 với **195 test**
> tự động (cộng 3 benchmark chỉ chạy khi hiện cửa sổ). Xem [Lộ trình](#lộ-trình) (ghi chú: **chưa kiểm thử thực địa trên VM Windows 10 sạch**).

## Weka là gì, Waka là gì

[Weka](https://ml.cms.waikato.ac.nz/weka/) là bộ thư viện machine learning của Machine Learning
Group, University of Waikato, New Zealand — phát hành dưới GPL-3.0-or-later. Nó mang theo
Explorer, bộ GUI Swing mà hầu hết sinh viên gặp đầu tiên.

Waka là một GUI khác cho cùng bộ thư viện đó. Nó **không** cài đặt lại một thuật toán, filter,
phép đánh giá hay metric nào của Weka — phần phân tích vẫn là của Weka, link thẳng trong cùng
process qua `weka-stable` 3.8.7. Cái tên nói rõ nó là front end cho cái gì, mà không tự nhận
mình là cái đó.

## Vì sao có project này

Weka 3.8.7 đã ship sẵn skin FlatLaf, nên *"cũng thế nhưng đẹp hơn"* không phải là lý do, và
không bao giờ được trở thành lý do. Bốn việc Explorer làm tệ mới là toàn bộ lý do:

| Explorer | Waka |
|---|---|
| `GenericObjectEditor` là hộp thoại modal, chặn đúng cái dataset bạn đang chỉnh tham số cho nó | Không có modal nào. Form tham số là panel ở trong cửa sổ, đóng / tách ra / mở thành tab được |
| Một lần chạy không huỷ được | Việc dài chạy ở subprocess, vì đó là cách duy nhất huỷ thật |
| Result history chết theo process | History sống qua restart, so sánh hai lần chạy cạnh nhau |
| Mỗi lần một dataset | Nhiều dataset mở cùng lúc, mỗi cái một document tab |

## Nền tảng

| Phần | Chọn | Vì sao, ngắn |
|---|---|---|
| JDK | **Java 25 LTS** (Temurin), bundle kèm app | Máy đang có 21; app ship JRE riêng |
| UI | **JavaFX 27 + AtlantaFX 3.0.0** | 27 có bản sửa D3D9 swap-chain làm Mica chạy trên painter nhanh, cộng các fix cho table lớn |
| ML | **weka-stable 3.8.7** từ Maven Central | Đúng bản các installer chính thức ship; `commons-compress` phải khai báo tay |
| Build | **Maven**, 3 module `core` → `app` → `dist` | `core` không có UI và là chỗ duy nhất `import weka.*` |
| Đóng gói | **jpackage app-image → Inno Setup 7** | Cài theo user, không cần quyền admin |
| Nền tảng đích | **Windows x64** | Mica qua `StageStyle.UNIFIED`; macOS/Linux là NON-goal |

## Cài đặt (Windows x64, không cần quyền admin)

Chạy `Waka-Setup-0.1.0.exe` (hoặc `Waka-Setup-<version>.exe`). Installer chạy theo từng user
(`PrivilegesRequired=lowest`), không bật UAC hỏi quyền admin và cài đặt vào:

```text
%LOCALAPPDATA%\Programs\Waka
```

Gói cài đặt đã bundle sẵn **JRE 25** và **JavaFX 27** (gồm `javafx.media`, `java.net.http`,
`jdk.crypto.ec`), nên máy người dùng không cần cài sẵn Java.

Dữ liệu người dùng nằm tách biệt hoàn toàn ngoài thư mục cài đặt và được giữ nguyên khi gỡ cài đặt:

- `%APPDATA%\Waka\` — `settings.json`, `keymap.json`, và `history/` (lịch sử chạy bền vững)
- `%USERPROFILE%\wekafiles\` — thư mục gói Weka dùng chung

> **Ghi chú thực địa.** Installer `Waka-Setup-0.1.0.exe` (51.9 MB) đã được build và kiểm tra
> cài/gỡ im lặng per-user không quyền admin trên Windows 11 24H2 (build 26100), giữ nguyên
> `%APPDATA%\Waka`. Việc chạy thử trực tiếp trên **VM Windows 10 sạch không quyền admin vẫn chưa
> được thực hiện**; nhánh fallback sang nền đục `.mica-off` khi DWM không hỗ trợ Mica trên Windows 10
> hiện mới được xác nhận qua bài test tự động off-screen.

## Âm thanh màn hình About (`assets/audio/`)

Thư mục [`assets/audio/`](assets/audio/README.md) được ship **rỗng** (chỉ kèm `README.md`): Waka phân
phối theo **GPL-3.0-or-later** vì link `weka-stable` 3.8.7 trong cùng process, nên không thể đính
kèm file âm thanh có bản quyền vào repo hay bộ cài công khai.

Để phát nhạc cá nhân trong màn hình **About** (`javafx.media`), đặt một file `.mp3`, `.wav`,
`.m4a`, `.aac` hoặc `.aiff` vào một trong các vị trí (theo thứ tự ưu tiên):

1. `-Dwaka.audioDir=<đường dẫn>`
2. `<thư mục cài đặt>\assets\audio` (khi chạy bản đã cài từ installer)
3. `<thư mục chạy>\assets\audio` (khi chạy từ mã nguồn)

Mở **About** từ **Settings**, Command Palette (`Application: About Waka`), hoặc bấm vào nhãn
`Weka 3.8.7` trên thanh trạng thái. Nếu thư mục rỗng hoặc không phát được file, màn hình About
giữ nguyên nút **Open Official Video** để mở video chính thức trên trình duyệt mặc định.

## Cài môi trường

Đây là đúng cấu hình đã được xác nhận chạy được ở S00 trên máy build, kèm những cái bẫy đã mất
thời gian một lần rồi.

**1. Windows.** x64, build 26100 trở lên (Windows 11 24H2). Máy build báo ProductName là
`Windows 10 IoT Enterprise LTSC 2024` nhưng `CurrentBuildNumber` là 26100 — đừng tin cái tên,
tin cái số build.

**2. Temurin JDK 25.** Cài bản x64 từ [adoptium.net](https://adoptium.net/). Trên máy build nó
nằm ở `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`.

Vì `JAVA_HOME` mặc định trên máy đang trỏ về JDK 21, hãy đặt `JAVA_HOME` cho phiên lệnh
hiện tại rồi chạy build/test qua Maven wrapper:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
.\mvnw.cmd verify
```

> **Bẫy.** `java -version` trơn trên máy này trả lời **21**, vì Machine `PATH` thắng. Luôn đặt
> `$env:JAVA_HOME` trỏ tới JDK 25 trong phiên lệnh trước khi chạy `.\mvnw.cmd` để tránh lỗi
> version class file hoặc test fork sai JDK.

**3. Maven 3.10.0.** `winget` không hề có package `Apache.Maven`, nên dùng scoop:

```bash
scoop install maven
```

Nó nằm ở `~\scoop\apps\maven\current`, `bin` được thêm vào User `PATH`. scoop **không** tạo shim
`mvn` dưới `scoop\shims`. Kiểm tra `mvn -v` — dòng `Java version` phải là 25.

**4. Toạ độ dependency** (đã xác nhận resolve được hết):

- JavaFX GA trên nhánh 27 là chuỗi phiên bản `27` trơn — không tồn tại `27.0.1`.
- AtlantaFX 3.x chỉ có đúng `3.0.0`.
- `weka-stable` đánh dấu `commons-compress` là optional nên nó **không** được kế thừa transitive.
  Không khai báo tay thì việc đọc `.arff.gz` và `.arff.bz2` fail lúc runtime, không phải lúc build.

**5. Inno Setup 7.** Đã cấu hình trong `installer/waka.iss`. Build cả app-image lẫn bộ cài
`installer\Output\Waka-Setup-<version>.exe` bằng script:

```powershell
.\installer\build-installer.ps1
```

Hoặc chạy tay hai bước (với `$env:JAVA_HOME` trỏ tới JDK 25):

```powershell
.\mvnw.cmd -Ppackage clean package
iscc installer\waka.iss
```

**Chạy thử spike:** `cd spike`, rồi dùng `mvnw` trong đó. `spike/` có pom riêng, **ngoài** reactor
Maven, và sống lâu hơn S00 có chủ ý — khi JavaFX 28 ra, chạy lại các probe trong đó và so với số
cũ thay vì tranh luận theo ký ức. Toàn bộ số đo và caveat nằm ở [`spike/README.md`](spike/README.md).

## Lộ trình

Mỗi stage có bài test thoát riêng; chi tiết và tiến độ nằm ở
[`memory/ROADMAP.md`](memory/ROADMAP.md).

| Stage | Nội dung | Trạng thái |
|---|---|---|
| **S00** | Chứng minh nền tảng: Mica trên `StageStyle.UNIFIED` + painter nhanh, 100k dòng ở 60fps, 2.000 thuộc tính, và đo trần số cột thật | ✅ xong 2026-10-08 |
| **S01** | Vỏ ứng dụng: icon rail, document tabs, bottom panel, status bar, command palette, keymap xoá được binding mặc định — không một lệnh gọi Weka nào | ✅ xong 2026-12-06 |
| **S02** | Bộ sửa tham số sinh từ `OptionHandler.listOptions()`, thay thế hộp thoại `GenericObjectEditor` | ✅ xong 2026-12-06 |
| **S03** | Một lát dọc Preprocess + Classify end to end — chứng minh engine split, run model, cancel và history cùng lúc | ✅ xong 2026-12-07 |
| **S04** | Cluster, Associate, Select attributes, Visualize — lặp lại, không phát minh | ✅ xong 2026-12-07 |
| **S05** | Package manager trên `WekaPackageManager`: pin version, xem trước dependency, ba trạng thái cài/chưa load/có sẵn, màn hình About + trình phát audio | ✅ xong 2026-12-07 |
| **S06** | Ship: installer bundle JRE riêng, cập nhật GitHub Releases, kiểm toán 0 hộp thoại xác nhận, chạy trên Windows 10 không cần admin | ✅ xong code & installer (Win11 26100); chưa thử VM Windows 10 sạch |

Những thứ **không** làm ở v1 được ghi rõ là NON-goal trong
[`memory/ROADMAP.md`](memory/ROADMAP.md) — KnowledgeFlow, Experimenter, nhúng panel Swing của package,
UI kết nối database, build macOS/Linux, và gói ngôn ngữ thứ hai. Mỗi dòng ở đó là một yêu cầu
mà session sau phải từ chối.

## Cấu trúc repo

```
assets/      tài nguyên kèm phân phối (assets/audio/ ship rỗng kèm hướng dẫn)
core/        thư viện lõi không JavaFX, nơi duy nhất gọi weka.*
app/         giao diện JavaFX + AtlantaFX và bộ test off-screen
dist/        cấu hình đóng gói jlink / jpackage
installer/   script Inno Setup 7 (waka.iss) và script build installer (build-installer.ps1)
design/      mockup HTML cho các màn hình phức tạp
memory/      lộ trình (ROADMAP.md) và đặc tả kỹ thuật (SPEC.md)
spike/       mã S00 dùng một lần, pom riêng ngoài reactor Maven
CLAUDE.md    hướng dẫn khởi động, lệnh build/test và quy tắc cốt lõi
```

`memory/` được git theo dõi **có chủ ý**, và công khai có chủ ý. Mọi thay đổi ở lộ trình hay
đặc tả đều hiện ra thành diff và lùi lại được. Nếu bạn muốn hiểu các lựa chọn kiến trúc và
bẫy kỹ thuật trong code này, xem [`memory/SPEC.md`](memory/SPEC.md).

## Giấy phép

**GPL-3.0-or-later.** [`LICENSE`](LICENSE) là bản GPL-3.0 nguyên văn.

Weka: Copyright © University of Waikato, Hamilton, New Zealand — GPL-3.0-or-later, không có
linking exception. Waka link `weka-stable` trong cùng process, nên nó là derivative work và
GPL là bắt buộc, không phải lựa chọn. Việc này được chấp nhận một cách cố ý: đổi lại chúng ta
có object `Instances` / `Evaluation` / `Package` có kiểu, toàn bộ API package manager chạy
headless, và không phải parse stdout. Màn hình About trong app sẽ dẫn lại Weka upstream và mang
theo thông báo GPLv3 — đó là nghĩa vụ giấy phép, không phải đồ trang trí.

Không có file âm thanh nào được commit vào repo này.
