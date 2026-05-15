# PulseWatch Android 在线打包说明

这个工程可以不安装 Android Studio，直接用 GitHub Actions 在线打包 debug APK。

## 方法：GitHub Actions 在线打包

1. 登录 GitHub，新建一个 repository。
2. 把本工程 `PulseWatchAndroid` 文件夹里的所有内容上传到 repository 根目录。注意需要包含 `.github/workflows/build-debug-apk.yml`。
3. 进入 repository 的 `Actions` 页面。
4. 左侧选择 `Build Debug APK`。
5. 点击 `Run workflow`。
6. 构建完成后，打开本次 workflow run，在页面底部 `Artifacts` 区域下载 `PulseWatch-debug-apk`。
7. 解压 artifact，里面的 `app-debug.apk` 就是可安装包。

## 安装到小米 13 Ultra

1. 把 `app-debug.apk` 发送到手机。
2. 在 MIUI/HyperOS 中允许当前文件管理器或浏览器“安装未知应用”。
3. 安装 APK。
4. 首次打开 App 时允许蓝牙扫描、蓝牙连接等权限。
5. 在华为手表上开启心率广播后，再连接读取。

## 说明

- `app-debug.apk` 是调试包，适合自己手机测试。
- 如果要发布到应用商店，需要生成 release keystore 并构建 release APK/AAB。
- 本 App 读取标准 BLE Heart Rate Service，即 0x180D / 0x2A37。若手表没有以标准服务广播心率，需要进一步适配设备私有协议。
