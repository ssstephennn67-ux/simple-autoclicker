# 簡易連點器（Simple Auto Clicker）

一個極簡的 Android 懸浮連點器 App（Kotlin + `AccessibilityService`），無廣告、免 Root。

## 功能特色
- **懸浮按鈕（FAB）**：開啟無障礙服務後顯示可自由拖曳的藍色懸浮按鈕。
- **拖曳方框選位**：點擊 FAB 後出現可拖曳的目標方框與「確定／取消」控制列。
- **每秒點擊一次**：按「確定」後，目標方框轉為綠色並穿透觸控，1 秒後開始每秒點擊方框中心一次；點擊紅色停止按鈕或關閉螢幕即可停止。
- **長按開啟設定**：長按藍色或紅色懸浮按鈕（FAB）即可直接開啟 App 設定畫面（顯示／隱藏 FAB、停止連點、無障礙設定與應用程式資訊）。
- **內建點擊測試區**：可在 App 內直接測試連點座標與次數。

## 安裝方式
1. 直接點擊下載最新版 APK（v1.1）：[下載 simple-autoclicker.apk](https://github.com/ssstephennn67-ux/simple-autoclicker/raw/v1.1/dist/simple-autoclicker.apk)（或前往 [Release v1.1](https://github.com/ssstephennn67-ux/simple-autoclicker/releases/tag/v1.1) 頁面）並安裝。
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
