# AndroidPad

Android端末をBluetoothマウスとしてMacに接続し、画面をトラックパッドとして使うAndroidアプリです。

## ビルド

Android Studioでこのディレクトリを開き、Android SDK Platform 36を使って実機に `app` を実行します。コマンドラインでは JDK 17 以上と Android SDK を設定して、次を実行します。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Android 9以降がインストール対象です。実際に使うにはAndroid端末のBluetooth HID Device対応が必要です。

## Macに接続する

1. AndroidPadを開き、求められたらBluetoothの権限を許可します。
2. **Macとペアリング** を押し、Androidの検出許可を承認します。
3. Macの **システム設定** で **Bluetooth** を開き、Android端末の名前を選びます。確認が表示されたら、両方の端末で承認します。
4. 操作画面が表示されない場合は、AndroidPadの **ペアリング済みのPC** からMacを選択します。Macが見当たらない場合は **その他の機器を表示** を押します。
5. 操作画面が表示されたら、1本指でカーソルを移動し、2本指で縦スクロールします。操作面の1本指タップは左クリック、2本指タップは右クリックです。下端の左ボタンを押しながら、別の指で操作面を動かすとドラッグできます。
6. AndroidPadを開き直したら、ペアリング済み一覧でMacを選択して再接続します。

## 3本指スワイプにキーを割り当てる

1. AndroidPadで **3本指の設定** を開き、上下左右から変更する方向を選びます。初期値は各方向とも **割り当てなし** です。
2. 送信するキーを1つ選びます。必要に応じて Control、Shift、Option、Command を組み合わせます。
3. 保存して操作画面に戻ります。選んだ方向に3本指でスワイプすると、MacにBluetoothキーボード入力として届きます。

iPadに接続する場合、Control+矢印によるSpaces切り替えは使えません。割り当て画面の **iPad presets** から、ホーム画面（Command+H）、アプリ切り替え（Command+Tab）、Spotlight（Command+Space）、Dock、戻る／進む、タブ移動、スクリーンショットなどを選べます。

キャッシュされたマウス専用の情報がMacに残っていて、割り当てたキーが届かない場合は、MacとAndroidでペアリングを解除してから再ペアリングしてください。

## カーソル移動の実装

- カーソル感度は画面密度に依存しない **2.5 HIDカウント/dp** です。 [android-bluetooth-mouseの感度初期値](https://github.com/HazenBabcock/android-bluetooth-mouse/blob/561605033397281ae2137eb7558ce0dd05ee0274/app/src/main/java/org/hbabcock/adbtm/MainActivity.kt#L185-L189)
- タップ判定にはAndroidの `scaledTouchSlop` を使います。カーソル移動と縦スクロールはその40%で開始します。縦スクロールは移動量を最も近いホイール目盛りに丸め、端数を次の入力に繰り越します。 [AndroidXのドラッグ判定](https://android.googlesource.com/platform/frameworks/support/+/0c5fa424e6e249fb0a908e98d4ca752f5a56575b/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/DragGestureDetector.kt)
- Bluetooth HIDの送信は専用スレッドで行います。通常は8ms間隔で移動量を合算し、送信に時間がかかると間隔を広げます。古い移動は破棄し、ボタンの押下と解放の順序は保ちます。 [bluetrackの送信処理](https://github.com/aiwaki/bluetrack/blob/70eea19dcf47deb1c9f893858e1fe3784fccb138/README.md#L42-L51)
- 指の移動が同じ方向に続いたあとに入力が短く途切れた場合だけ、直前の速度から少量の移動を補います。指を離したときやドラッグ中は予測を止めます。 [bluetrackの予測処理](https://github.com/aiwaki/bluetrack/blob/70eea19dcf47deb1c9f893858e1fe3784fccb138/android/app/src/main/kotlin/dev/xd/bluetrack/ui/TouchMotionPredictor.kt)
- HIDレポートではX/Yに16ビットを使い、速いスワイプの移動量を1回で送ります。更新後にカーソルが正しく動かない場合は、MacとAndroidでペアリングを解除し、もう一度ペアリングします。 [keyboardkuのHIDレポート](https://github.com/yoelkh/keyboardku/blob/1c0797a26627a2a4efe6ec9cea1cc39ef96662b3/android/app/src/main/kotlin/id/keyboardku/transport/BtHidTransport.kt#L345-L359)
