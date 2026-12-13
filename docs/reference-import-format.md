# 帧集参考图库导入格式 v1

交付 UTF-8 JSON 文件。每个文件放 1–1000 条记录，姿势、服装、人像可以混装。请使用 [JSON Schema](reference-import.schema.json) 校验，并参考 [三类素材示例](reference-import.sample.json)。

```json
{
  "version": 1,
  "publish": false,
  "items": [
    {
      "library": "pose",
      "externalId": "POSE-001",
      "title": "坐姿 · 单膝支撑",
      "source": {
        "key": "example-archive",
        "name": "示例档案",
        "url": "https://example.com/poses/001"
      },
      "images": [
        {
          "url": "https://media.example.com/poses/001-front.jpg",
          "variant": "mannequin",
          "view": "front"
        }
      ]
    }
  ]
}
```

## 采集与清洗

- `library` 固定为 `pose`（动作姿势）、`costume`（服装穿搭）或 `portrait`（人像发型）。
- 同一个站点固定使用一个 `source.key`。用稳定的原站编号作为 `externalId`。导入以 `library + source.key + externalId` 更新已有记录，并保留原记录 ID。
- `title` 用于卡片显示。可提供 `description`、`prompt`、`author`、`license`、`sensitive` 和 `popularityRank`。仅在来源明确时填写授权及热榜名次。敏感素材须标记 `sensitive: true`。
- `source.url` 填素材对应原页面的 HTTP(S) 地址。`images[].url` 填浏览器可直接打开的图片地址。可提供 `thumbnailUrl`、`alt`、`width`、`height`。宽高要同时填写。
- 后台新增或编辑素材时可以直接上传 JPG、PNG，也可以和外链混排。导出的 JSON 只包含本地图片的接口路径，不含文件内容。跨环境迁移时需一并复制 `FRAMESET_MEDIA_ROOT` 下的 `references/` 目录，再导入清单。
- 同一姿势的多角度和白模、深度图放在同一条记录的 `images` 下。数组顺序控制展示顺序。图片类型 `variant` 可填 `reference`、`mannequin`、`depth`，角度 `view` 可填 `front`、`top`、`low`、`side`、`three-quarter`、`back`。未知角度可省略。
- 筛选项写入 `facets` 数组。每项包含 `group`、`key`、`label`，例如 `{"group":"hair-length","key":"short","label":"短发"}`。同库、同组、同编码使用统一名称。动作、穿搭和发型等分类按导入文件的标签入库。省略 `facets` 的素材发布后也可通过「全部」或「素材来源」查找。来源和热榜名次由独立字段提供。
- [参考站分类字典 CSV](reference-dictionary.csv) 列出了预置名称和对应编码。已有选项按字典编码匹配，重复导入会保留管理员维护的名称。CSV 中服装的 `source` 行对应导入文件里的 `source.key` 和 `source.name`。

| 图库 | `facets[].group` |
| --- | --- |
| `pose` | `body`（全身、上半身等）、`action`（站姿、坐姿等） |
| `costume` | `style`（写实、动漫）、`category`（季节和场景分类）、`garment`（单品）、`color`（颜色） |
| `portrait` | `type`（正脸参考、造型氛围）、`hair-length`（发长）、`hairstyle`（发型） |

人像清单也兼容 `group: "portrait"`，导入时统一归入 `type`。例如 `{"group":"portrait","key":"face","label":"人像"}` 会自动创建编码为 `face` 的「人像」类型，已有同编码类型时复用原项并保留管理员维护的名称。导出时使用标准组名 `type`。

## 从 X 导入服装或姿势

在后台「服装穿搭库」或「动作姿势库」选择「从 X 导入」，粘贴公开帖子链接并抓取预览。每张选中的配图独立入库，保留作者、原帖链接、原图地址和尺寸。可修改标题，动作库还可选择参考图、素体白模或深度图。「导入后立即发布」默认勾选，仅发布本次新增的素材。取消勾选可保存为草稿。

同一图库按来源和原帖图片序号去重，取消勾选不改变后续图片的序号。此入口调用 `POST /api/admin/references/import?skipExisting=true`，跳过已有记录并保留其标签、图片和发布状态。

## JSON 导入方式

登录后台，展开「参考图库」，进入任意子图库后点击「导入 JSON」。点击上传区域选择文件，或将一个 JSON 文件拖入该区域。后台页面接受最大 24 MiB 的文件，素材按文件中的 `library` 字段归入对应图库。也可调用带管理员会话和 CSRF 校验的 `POST /api/admin/references/import`，请求类型为 `application/json`。

`publish` 缺省为 `false`，新记录入草稿，已存在记录保留发布状态。`publish: true` 会发布整批记录。重导会完整替换该记录的元数据、图片和筛选项。批内身份重复或存在无效项时整批回滚。成功响应包含 `processed` 和 `published`（本次按文件要求发布的数量）。

[本地演示数据](reference-demo.local.json)使用项目自带的图片，图片地址以本机 `http://127.0.0.1:3100` 为准。
