# Namatsuri Discord Link (`namatsuri_discord`)

Minecraft **1.21.1** / NeoForge **21.1.267** 向けの**サーバー側専用** Discord 連携 MOD です。  
クライアントへの導入は不要で、サーバーの `mods/` フォルダに入れるだけで動作します。

## 主な機能

1. **Discord と Minecraft の連携**
   - 外部ライブラリ不要（Java 21 標準の `HttpClient` / `WebSocket` を使用）で軽量に動作します。
2. **連携チャット（デフォルトは無効）**
   - `config/namatsuri_discord-common.toml` の `[chat] enabled = true` または `/discordlink chat enable` で有効化できます。
   - Minecraft ⇄ Discord の双方向チャット、参加・退出通知に対応しています。
3. **ステータス Embed 表示**
   - サーバーが **オンライン / オフライン** か、および **参加人数（オンライン数 / 最大人数）**・参加中プレイヤー一覧を Embed で表示・自動更新します。
   - 初回送信したメッセージ ID を `config/namatsuri_discord_state.json` に保存し、同じメッセージを編集し続けます（サーバー停止時はオフライン表示へ更新してから終了します）。
4. **起動時カスタム Embed 送信**
   - サーバー起動時に、タイトル・説明文・カラー・Author・サムネイル・メイン画像・フッター・カスタムフィールドを自由に設定した Embed を送信します。

---

## ビルド方法

Java 21（JDK 21）がインストールされていれば、Gradle 本体を事前にインストールしていなくても Gradle Wrapper でビルドできます（初回実行時に Gradle 9.2.1 が自動ダウンロードされます）。

Windows (PowerShell):
```powershell
.\gradlew.bat build
```

macOS / Linux:
```bash
./gradlew build
```

ビルドが成功すると、`build/libs/namatsuri_discord-1.0.0.jar` が生成されます。  
この JAR ファイルを NeoForge 1.21.1 (`21.1.267`) サーバーの `mods/` フォルダに配置してください。

---

## Discord Bot セットアップ手順

1. [Discord Developer Portal](https://discord.com/developers/applications) で新しいアプリケーションを作成し、**Bot** タブから Bot Token を取得します。
2. **Bot** タブ内の **Privileged Gateway Intents** で、**Message Content Intent** を **ON** にします（Discord → Minecraft のチャット連携に必要です）。
3. **OAuth2 → URL Generator** で `bot` スコープを選択し、以下の権限を付与してサーバーに招待します。
   - `View Channels`（チャンネルを見る）
   - `Send Messages`（メッセージを送信）
   - `Embed Links`（埋め込みリンク）
   - `Read Message History`（メッセージ履歴を読む）

---

## 設定ファイル (`config/namatsuri_discord-common.toml`)

サーバーを一度起動すると `config/namatsuri_discord-common.toml` が生成されます。

```toml
[discord]
botToken = "YOUR_DISCORD_BOT_TOKEN"
defaultChannelId = "123456789012345678"
requestTimeoutSeconds = 10

[chat]
# デフォルトは false（無効）です
enabled = false
channelId = ""
mcToDiscord = true
discordToMc = true
mcToDiscordFormat = "**<{player}>** {message}"
discordToMcFormat = "&9[Discord]&r <&b{user}&r> {message}"
ignoreBotMessages = true
allowMentions = false
sendJoinLeaveMessages = false

[status_embed]
enabled = true
channelId = ""
messageId = ""
serverName = "Minecraft Server"
onlineTitle = "{server_name} - オンライン"
offlineTitle = "{server_name} - オフライン"
onlineColor = "#57F287"
offlineColor = "#ED4245"
showPlayerList = true
updateIntervalSeconds = 60

[startup_embed]
enabled = true
channelId = ""
content = ""
title = "サーバーが起動しました！"
description = "Minecraftサーバーがオンラインになりました。みなさんの参加をお待ちしています！"
color = "#5865F2"
fields = ["バージョン|{mc_version}|true", "最大人数|{max}人|true"]
```

### 使用可能なプレースホルダー

- **起動時 Embed (`[startup_embed]`)**: `{server_name}`, `{mc_version}`, `{online}`, `{max}`
- **ステータス Embed (`[status_embed]`)**: `{server_name}`, `{online}`, `{max}`
- **連携チャット (`[chat]`)**: `{player}`, `{user}`, `{username}`, `{message}`

---

## 管理コマンド（OP権限レベル 2 以上）

| コマンド | 説明 |
| --- | --- |
| `/discordlink status` | 現在の連携状態を表示し、ステータス Embed を即時更新します |
| `/discordlink chat enable` | 連携チャットを有効化し、設定ファイルに保存します |
| `/discordlink chat disable` | 連携チャットを無効化し、設定ファイルに保存します |
| `/discordlink reload` | 設定変更を再適用し、必要に応じて Gateway を再接続します |
| `/discordlink teststartup` | 起動時カスタム Embed をテスト送信します |
