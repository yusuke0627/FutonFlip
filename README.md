# FutonFlip

同一ローカルネットワーク（Wi-Fi）上のスマートフォン（Webブラウザ）をリモコンにして、Android端末のページめくり・スクロール・カーソル操作を行うためのツールです。

Android端末側で軽量なHTTP / WebSocketサーバーと `AccessibilityService` を動かし、クライアント側（iPhone等）には静的Webアプリを直接配信する構成をとっています。クライアント側に専用アプリをインストールする必要はありません。

## 画面イメージ

### クライアント側（Web UI）

| 読書モード | カーソルモード |
| :---: | :---: |
| <img src="docs/images/client-reading.png" width="260" alt="クライアント側 読書モード"> | <img src="docs/images/client-cursor.png" width="260" alt="クライアント側 カーソルモード"> |

### サーバー側（Androidアプリ）

| 初期状態（権限設定ガイド） | 稼働中（クライアント接続済） |
| :---: | :---: |
| <img src="docs/images/server-setup.jpg" width="280" alt="サーバー側 初期状態"> | <img src="docs/images/server-running.jpg" width="280" alt="サーバー側 稼働中"> |

## できること

### 読書モード
- 画面の左右タップ、または左右スワイプによるページ送り・戻し
- 左綴じ（横書き・洋書）と右綴じ（縦書き書籍・漫画）のスワイプ方向切替
- 縦スワイプによるスクロール（スワイプした距離に応じて移動量を 12%〜40% の範囲で可変調整）

### カーソルモード
- 1本指ドラッグによるオーバーレイカーソルの相対移動
- タップによるカーソル位置のクリック（タップジェスチャー送信）
- 2本指上下スワイプによる可変スクロール
- Androidの「戻る」「ホーム」操作の実行
- 無操作状態が5秒続いた場合のカーソル自動非表示

### その他
- 暗所での利用を想定した黒背景（`#000000`）のWeb UI
- ホーム画面追加（PWA）によるアドレスバー非表示でのフルスクリーン表示
- WebSocketの自動再接続（指数バックオフ、ハートビート監視、スリープ復帰時の即時再接続、切断時のRESTフォールバック）
- Androidアプリ画面上での接続URL・QRコード表示および接続クライアント数の確認

## 仕組み

1. **Android側（サーバー / 操作実行）**
   - `RemoteForegroundService` 上で Ktor（CIO）によるHTTP / WebSocketサーバー（デフォルトポート `8080`）を起動します。
   - `assets/web/` 配下の静的ファイル（HTML / CSS / JS）を配信し、`/ws`（およびフォールバック用の `POST /api/command`）で操作コマンドを受信します。
   - `PageTurnAccessibilityService` が `dispatchGesture()` でスワイプ・タップを実行し、`TYPE_ACCESSIBILITY_OVERLAY` でカーソルを描画します。
2. **クライアント側（リモコンWebアプリ）**
   - Android側のローカルURLへブラウザでアクセスして使用します。
   - タッチ操作をコマンドJSONへ変換し、WebSocketでAndroid側へ送信します。

## セットアップと使い方

### 1. APKのインストール
1. GitHub Actions の `Android CI` ワークフローから `futonflip-debug-apk` をダウンロードし、ZIPを解凍します。
2. `app-debug.apk` をAndroid端末へ転送し、インストールします。
   - 初回のみ、提供元アプリからの「不明なアプリのインストール」を許可する必要があります。

### 2. Android側の初期設定
1. FutonFlipを起動し、**「ユーザー補助設定を開く」** から FutonFlip を有効にします。
   - Android 13以降でAPK直接インストール時に「制限付き設定」により有効化できない場合は、アプリ内の **「アプリ情報を開く（制限付き設定を許可）」** → 右上メニュー（⋮）→ **「制限付き設定を許可」** を先に有効にしてください。
2. **「リモコンサーバー」** のスイッチをONにします。

### 3. クライアント側からの接続
1. Android端末と同じWi-Fiに接続したiPhone等のカメラで、Android画面に表示されたQRコードを読み取り、ブラウザで開きます。
2. iOS Safariの場合は、共有メニューから **「ホーム画面に追加」** を行うと、フルスクリーンで操作できます。
3. Android端末側でKindle等の読書アプリを開き、クライアント側から操作します。

## 技術スタック

- **Android**: Kotlin, Jetpack Compose (Material 3), Android AccessibilityService
- **ローカルサーバー**: Ktor Server (CIO, WebSockets), kotlinx.serialization
- **QRコード生成**: ZXing (`core`)
- **クライアントWeb UI**: HTML / CSS / JavaScript（依存ライブラリなし）
- **CI**: GitHub Actions（ユニットテスト、Debug APKビルド、固定デバッグキーによる署名）

## ビルドとテスト

```bash
# ユニットテストの実行
gradle testDebugUnitTest

# Debug APKのビルド
gradle assembleDebug
```

## 制約・注意点

- Android端末とクライアント端末は同一のローカルネットワーク（Wi-Fi）に接続している必要があります。APアイソレーション（プライバシーセパレータ）が有効なWi-Fi環境では通信できません。
- ローカルIPアドレスへのHTTP / WebSocket接続を使用します。iOSの一部のブラウザでは、端末設定の「ローカルネットワーク」権限が有効である必要があります。
- iOS Safariは Vibration API（`navigator.vibrate()`）に非対応のため、操作フィードバックは画面端の低輝度パルス表示と、任意で有効化できるクリック音で行います。
