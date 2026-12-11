# オートプランナー

課題と空き時間を登録すると、自動で「この時間にこれをやる」を組み立てる Android アプリ。

## GitHub でビルドする
1. このフォルダの中身をリポジトリのルートに置いて push する
   (`.github/workflows/android.yml` がルート直下にあること)
2. GitHub の **Actions** タブ → **Android CI** を開く
3. 実行が終わったら、ページ下部の **Artifacts** から `app-debug-apk` をダウンロードする
   (zip の中に `app-debug.apk` が入っている)

`main` / `master` への push、Pull Request、Actions タブからの手動実行(Run workflow)で動く。
ここで作られるのはデバッグ版 APK(署名は debug キー)。

## ローカルでビルドする
Android Studio で開くか、Gradle 8.9 以上で `gradle assembleDebug`。
