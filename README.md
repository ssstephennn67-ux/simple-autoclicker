# 簡易連點器（Simple Auto Clicker）

一個極簡的 Android 懸浮連點器與《怪物彈珠》滑動工具（Kotlin + `AccessibilityService`），無廣告、免 Root。

## 功能特色（v1.3）
- **懸浮按鈕（FAB）**：開啟無障礙服務後顯示可自由拖曳的懸浮按鈕（藍色＝連點、橘色＝彈珠亂拉）。
- **時間／速度設定**：在 App 設定頁可自由調整執行間隔（`100ms`～`10s`）或一鍵套用快捷速度（`0.2s` / `0.5s` / `1s` / `2s` / `3s`），即時生效並自動記住設定。
- **怪物彈珠 1.0× 轉蛋角聚能對時（Perfect）**：
  - 採用補償式兩段連續手勢：快速拉出方向（`60ms`）→ 停住按壓並依實際經過時間補足剩餘按住毫秒 → 準時放手（預設 `700ms`，可於 `300ms`～`1500ms` 每 `10ms` 微調）。
  - **遊戲中即時微調**：執行時紅色停止鈕下方直接顯示 `P 700ms · 次數` 與 **`-10`／`+10`** 小按鈕，不必跳出遊戲即可即時校準。
  - 若需使用舊版單純亂拉，也可在設定頁關閉「轉蛋角 1.0× 聚能對時」開關。
- **浮動控制列快速切換**：點擊 FAB 後出現可拖曳方框與浮動控制列，可直接一鍵切換「連點／彈珠亂拉」。
- **長按開啟設定**：長按藍色、橘色或紅色懸浮按鈕（FAB）即可直接開啟 App 設定畫面。
- **點擊／亂拉測試區**：可在 App 內同時測試連點次數與亂拉距離、角度與持續時間（`ms`）。

## 安裝方式
1. 直接點擊下載最新版 APK（v1.3）：[下載 simple-autoclicker.apk](https://github.com/ssstephennn67-ux/simple-autoclicker/raw/v1.3/dist/simple-autoclicker.apk)（或前往 [Release v1.3](https://github.com/ssstephennn67-ux/simple-autoclicker/releases/tag/v1.3) 頁面）並安裝。
2. 開啟 App，點選**「前往開啟無障礙服務」**並啟用「簡易連點器」。
   - **Android 13 以上提示**：若系統顯示「受限設定」，請先點 App 內的**「開啟應用程式資訊（允許受限設定）」** → 右上角 `⋮` → **「允許受限設定」**，再返回開啟無障礙服務。

## 開發建置
- `minSdk`: 24（Android 7.0）
- `targetSdk` / `compileSdk`: 35（Android 15）
- 測試與建置 Debug APK：
  ```bash
  gradle testDebugUnitTest assembleDebug
  ```
- 建置已簽章 Release APK 需透過環境變數提供金鑰資訊：`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（金鑰檔置於 `app/release-keystore.jks`，不納入版本控制）。
