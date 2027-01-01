# 簡易連點器（Simple Auto Clicker）

一個極簡的 Android 懸浮連點器與《怪物彈珠》自動撞隊友／聚能對時工具（Kotlin + `AccessibilityService`），無廣告、免 Root。

## 功能特色（v1.6）
- **懸浮按鈕（FAB）**：開啟無障礙服務後顯示可自由拖曳的懸浮按鈕（藍色＝連點、橘色＝怪物彈珠）。
- **完全結束 App 按鈕（v1.6 新增）**：設定頁狀態卡提供紅色**「完全結束 App（關閉服務並退出）」**按鈕，確認後會立即停止動作、移除懸浮按鈕、呼叫 `AccessibilityService.disableSelf()` 關閉無障礙服務、從最近任務移除（`finishAndRemoveTask()`）並完全退出背景程式。
- **即時瞄準狀態提示＋藍綠隊友標記（v1.5）**：
  - 執行時懸浮標籤直接變色顯示結果：🟢 綠底 **`✓瞄準`**（成功辨識）、🟠 橘底 **`未識別(亂拉)`／`截圖冷卻中`**、🔴 紅底 **`無截圖權限`／`截圖失敗`**。
  - 可選全螢幕穿透式瞄準標記（預設開啟，可在設定頁隨時關閉）：每次出手短暫閃示**藍圈（自己 P1–P4）→ 綠圈（最近隊友＋信心%）**與連線箭頭，下次截圖前自動清除避免干擾。
- **怪物彈珠「自動撞最近隊友」（Android 11+）**：
  - 使用 Android 11 內建 `AccessibilityService.takeScreenshot()`（無須每次跳出錄屏權限視窗）。
  - 自動截圖辨識底部 4 位我方頭像與場上位置（支援同角艦隊多峰配對＋場上行動光圈判斷），鎖定離目前行動角色最近的隊友，反向拉出精準角度彈弓。
  - 若遇到過場動畫或特效遮擋暫時辨識失敗，會自動退回隨機方向亂拉。
  - **更新重要提醒**：從 v1.3 或更早版本升級至 **v1.6** 後，請至系統「無障礙設定」將「簡易連點器」**關閉再重新開啟一次**，讓 Android 啟用截圖權限（`canTakeScreenshot`）。
- **轉蛋角 1.0× 聚能對時（Perfect）**：
  - 補償式兩段連續手勢：快速拉出方向（`60ms`）→ 停住補足目標時間 → 準時放手（預設 `700ms`，可於 `300ms`～`1500ms` 每 `10ms` 微調）。
  - 執行時紅色停止鈕下方直接提供 **`-10`／`+10`** 即時微調按鈕。
- **時間／速度設定**：可於設定頁調整執行間隔（`100ms`～`10s`）與快捷速度（`0.2s` / `0.5s` / `1s` / `2s` / `3s`）；開啟自動撞隊友時會自動保留至少 `1.2s` 截圖冷卻間隔。
- **長按開啟設定**：長按藍色、橘色或紅色懸浮按鈕（FAB）即可隨時開啟 App 設定畫面。
- **點擊／亂拉測試區**：可同時測試點擊次數與滑動距離、角度與持續時間（`ms`）。

## 安裝方式
1. 直接點擊下載最新版 APK（v1.6）：[下載 simple-autoclicker.apk](https://github.com/ssstephennn67-ux/simple-autoclicker/raw/v1.6/dist/simple-autoclicker.apk)（或前往 [Release v1.6](https://github.com/ssstephennn67-ux/simple-autoclicker/releases/tag/v1.6) 頁面）並安裝。
2. 開啟 App，點選**「前往開啟無障礙服務」**並啟用「簡易連點器」（若是從 v1.3 或更早版本升級安裝，請先關閉再重新開啟一次）。
   - **Android 13 以上提示**：若系統顯示「受限設定」，請先點 App 內的**「開啟應用程式資訊（允許受限設定）」** → 右上角 `⋮` → **「允許受限設定」**，再返回開啟無障礙服務。

## 開發建置
- `minSdk`: 24（Android 7.0；自動撞隊友截圖需 Android 11 / API 30 以上）
- `targetSdk` / `compileSdk`: 35（Android 15）
- 測試與建置 Debug APK：
  ```bash
  gradle testDebugUnitTest assembleDebug
  ```
- 建置已簽章 Release APK 需透過環境變數提供金鑰資訊：`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（金鑰檔置於 `app/release-keystore.jks`，不納入版本控制）。
