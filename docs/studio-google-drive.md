# 后台壁纸同步到 Google 云盘

后台 AI 角色合成台的「保存到案例库」默认勾选「保存后立即发布」，取消勾选可存为草稿。连接 Google 云盘后，两种保存方式都会将案例里的同一张图片上传到选定的文件夹。在全局配置的「Google 云盘同步」可以查看进度或重试失败的任务。连接前生成的历史案例按原状保留。

## 在 Google Cloud 创建凭据

1. 新建项目，启用 Google Drive API 和 Google Picker API。[API 库](https://console.cloud.google.com/apis/library)
2. 在 Google Auth Platform 设置应用名称和受众。如果使用个人 Google 账号，受众选「外部」，测试期间把拥有目标文件夹的账号加入测试用户。「测试中」模式下的 Google Drive 授权通常会在 7 天后失效。[Google Auth Platform](https://console.cloud.google.com/auth/overview) · [令牌过期说明](https://developers.google.com/identity/protocols/oauth2#expiration)
3. 创建「Web 应用」类型的 OAuth 客户端。授权 JavaScript 来源填写 `http://127.0.0.1:3100`，授权重定向 URI 填写 `http://127.0.0.1:3100/api/admin/settings/studio-drive/callback`。部署到其他域名时，用后台页面的 HTTPS 来源替换这两处本地地址。[创建 OAuth 客户端](https://console.cloud.google.com/auth/clients)
4. 在同一项目创建 Picker API Key。API 限制选择 Google Picker API 和 Google Drive API。网站限制添加后台地址（本地为 `http://127.0.0.1:3100/*`）以及承载 Picker 的 `https://docs.google.com/*`。[Picker 凭据配置](https://developers.google.com/workspace/drive/picker/guides/web-picker-sample)

## 配置后台并授权

把以下配置写入 `server/.env`。Client Secret 只写入本地服务端配置。后台使用已有的 `FRAMESET_STUDIO_ENCRYPTION_KEY` 加密保存刷新令牌。

```dotenv
FRAMESET_GOOGLE_CLIENT_ID=填写 OAuth 客户端 ID
FRAMESET_GOOGLE_CLIENT_SECRET=填写 OAuth 客户端密钥
FRAMESET_STUDIO_DRIVE_PICKER_API_KEY=填写 Picker API Key
FRAMESET_STUDIO_DRIVE_REDIRECT_URI=http://127.0.0.1:3100/api/admin/settings/studio-drive/callback
```

重启服务端后，在后台「全局配置 → Google 云盘同步」点击「连接 Google 云盘」，完成授权并选择目标文件夹，例如「AI后台生成壁纸库」。以后在同一页点击「更换文件夹」，新保存的壁纸会上传到新的位置。历史文件和已排队的任务继续对应原文件夹。[Google Drive 权限说明](https://developers.google.com/workspace/drive/api/guides/api-specific-auth)
