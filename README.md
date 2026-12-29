# StickerHub

StickerHub 是一款 Android 本機貼圖瀏覽與 GitHub 增量同步工具，協助使用者快速檢索、複製並分享圖片、動圖與影片貼圖。

## 核心功能

- **純 SAF 本機資料夾存取**：透過 Android Storage Access Framework（`ACTION_OPEN_DOCUMENT_TREE`）遞迴讀取指定母資料夾內任意多層子資料夾，不申請任何傳統儲存空間權限。
- **多 GitHub 倉庫增量同步與斷線續傳**：支援公開與私有倉庫（Personal Access Token 以 Android Keystore AES/GCM 加密儲存），使用 ETag 304 檢查、Compare API 增量 Diff（超過 300 檔或 force-push 自動降級完整樹）、跨路徑 `blobSha` 本機復用（遠端改名／移動資料夾免重下並保留最愛）與 4 條並行下載；斷網或背景中斷時自動續傳；設定頁可切換「只多不少」或「同多同少（可選清理未追蹤手動檔案）」與「啟動時自動偵測變化並更新」。
- **高速本機 SAF 掃描**：全量掃描採用 Diff-only 寫入（未變更檔案零 SQLite 寫入），進入子資料夾時自動觸發單層局部快掃（1 次 SAF 查詢毫秒級更新）。
- **最愛標籤與免打字篩選搜尋**：縮圖右上角與全螢幕檢視器底部皆可一鍵切換最愛（白底空心／紅心標記），搜尋頁支援不輸入檔名直接依「最愛／圖片／動圖／影片」篩選，亦可搭配多關鍵字與資料夾範圍交叉查詢。
- **內建 GitHub Releases 自動檢查更新**：設定頁提供「啟動時自動檢查新版本」開關與手動檢查更新入口，偵測到新版本時直接顯示更新說明與下載連結。
- **多語言支援**：內建繁體中文、簡體中文、英文、日文，可於設定頁即時切換或跟隨系統語言。
- **跨語言即時搜尋**：索引與查詢共用 NFKC 正規化（全形/半形統一、大小寫統一、日文片假名轉平假名且保留濁音）、多關鍵字 AND 比對，支援範圍與類型（圖片/動圖/影片）篩選。
- **快速複製與社群分享**：長按縮圖可複製至剪貼簿（透過 `FileProvider` 與暫存清理機制）、呼叫系統分享或點選已安裝社群 App 快捷列（LINE、Telegram、WhatsApp、Messenger、Discord 等），亦支援多選批次分享與刪除。
- **全螢幕媒體檢視器**：支援雙指縮放、雙擊切換 1x / 2.5x、1:1 跟手下滑關閉，以及基於 Media3 ExoPlayer 的影片播放與降級開啟。
- **質感介面與可讀性**：依循微色階層次、深色模式標題自動降字重、等寬數字（`tnum`）、集中式動效與減少動畫支援，全介面皆使用圓角向量圖示且不含任何 emoji。

## 技術棧

- **語言與介面**：Kotlin、Jetpack Compose、Material 3、Navigation Compose（單 Activity）
- **架構與持久化**：MVVM + Repository、手動 DI（`AppContainer`）、Room、DataStore Preferences
- **網路與背景任務**：OkHttp、kotlinx.serialization、WorkManager（`dataSync` 前景服務）
- **媒體處理**：Coil 3（圖片、GIF、WebP、影片縮圖）、Media3 ExoPlayer
- **系統需求**：Android 7.0（API 24）以上，`compileSdk` / `targetSdk` 36

## 建置方式

1. 使用 Android Studio 開啟專案根目錄，或於本機安裝 JDK 17+ 與 Android SDK（API 36）。
2. 在專案根目錄建立 `local.properties` 並指定本機 SDK 路徑（此檔已加入 `.gitignore`，不應提交至 Git）：
   ```properties
   sdk.dir=<你的 Android SDK 路徑>
   ```
3. 執行建置指令：
   ```bash
   ./gradlew assembleDebug
   ./gradlew assembleRelease
   ```
4. 執行單元測試（含禁 emoji 檢查）：
   ```bash
   ./gradlew testDebugUnitTest
   ```

## 下載安裝檔

預編譯的 Release APK 請至本倉庫的 [GitHub Releases](https://github.com/zihuanfeng520/sticker-app/releases) 頁面下載對應版本。
