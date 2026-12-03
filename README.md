# OffScan

> 一款 100% 离线运行的 Android 文档扫描应用，所有图像处理、文字识别和文档导出全部在手机本地完成，**不向任何服务器上传任何数据**。

[![CI](https://github.com/99103248/OfflineScanner/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/99103248/OfflineScanner/actions/workflows/ci.yml)
[![Android Tests](https://github.com/99103248/OfflineScanner/actions/workflows/android-test.yml/badge.svg?branch=main)](https://github.com/99103248/OfflineScanner/actions/workflows/android-test.yml)
[![Latest Release](https://img.shields.io/github/v/release/99103248/OfflineScanner?label=APK&color=brightgreen)](https://github.com/99103248/OfflineScanner/releases/latest)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![Android](https://img.shields.io/badge/Android-10%2B-green.svg)](#)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.20-purple.svg)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material3-orange.svg)](https://developer.android.com/jetpack/compose)

> **想直接安装？** 到 [Releases](https://github.com/99103248/OfflineScanner/releases/latest) 页面下载 `offscan-vX.Y.Z-release.apk`（已签名，约 46 MB）。
>
> **想跑源码？** 第一次运行项目前，请先看 [SETUP.md](./SETUP.md) 完成开发环境搭建。

---

## 功能列表

- 📷 拍照扫描 / 从相册选图
- ✂️ **文档边缘自动检测**（OpenCV Canny + 轮廓查找）+ 四角点拖拽调整
- 📐 **透视矫正**（OpenCV `warpPerspective`）
- 🎨 滤镜：原图 / 增强 / 灰度 / 黑白（OpenCV 局部自适应二值化）/ **彩色去阴影**（OpenCV HSV 亮度背景归一化，保留红章与彩字）
- 🔤 **OCR 文字识别**：
  - **中文**：RapidOCR（PaddleOCR PP-OCRv4 模型 + ONNX Runtime）
  - **英文**：Google ML Kit
  - **AUTO**：自动判断中英比例并选择更合适的引擎
- 📚 多页文档管理（Room 本地数据库）
- 📄 **页面管理**：拍照/相册追加页面、删除、上移/下移、旋转 90°、设为封面
- 🗂️ **文档库多选**：长按批量删除（回收站）/ 收藏 / 导出 PDF
- 🔀 **排序与视图**：最近修改 / 创建时间 / 名称排序；列表 / 网格视图切换
- ✏️ **重命名**：文档库菜单与详情页均可重命名
- 🔍 **整份文档批量 OCR**：一键识别所有缺文字页面，带进度与失败统计
- 📤 导出为 **PDF / Word(.docx) / Excel(.xlsx) / TXT**
- 🖼️ 格式转换：图片互转（JPG / PNG / WebP）；**文档转图片**（PDF / Word / TXT → JPG / PNG / WebP；多页 PDF 支持「多张图片」或「一张长图」）
- ✂️ **矩形裁剪**：比例锁定（自由 / 1:1 / 4:3 / 16:9 / A4），另存为时可调压缩质量
- 🔄 **翻转 / 旋转**：水平、垂直、顺/逆时针 90°、±45° 任意角
- 🖊️ **批注与水印**（编辑页「批注」）
- 🟦 **打码脱敏**：黑块 / 马赛克遮挡证件号、手机号等敏感信息
- 🪪 **证件扫描**：身份证 / 护照正反面自动校正并合成一张 A4
- 🖨️ **系统打印**：通过 Android 打印服务打印文档或另存为 PDF
- 💾 **本地备份 / 恢复**：全部文档（图片 + OCR 文本与坐标）打包为 zip，可恢复到本机
- ⚙️ **设置中心**：默认滤镜、图片质量、PDF 纸张/最大边长、保存后自动 OCR、回收站保留天数、主题
- 📷 **相机增强**：实时文档边框检测预览、闪光灯/常亮手电筒补光、九宫格、前后摄切换、点击对焦、连拍缩略图胶片条
- 🧹 **回收站与缓存自动清理**：按设置天数自动清理过期回收站文档，自动回收临时缓存
- 📚 **连拍多页**：相机「连拍」后自动矫正保存
- 📝 **OCR 校对**：保留人工校对文本、可改字保存、基于二维文本框坐标导出 Excel 表格；支持日语/韩语离线模型
- 📦 **批量处理 / 拼接 / PDF 流式合并拆页抽页 / 相机实时扫码与相册扫码**
- 🔍 **文档搜索**：按名称或任意页 OCR 文字全文检索
- ⭐ **收藏置顶**：常用文档一键置顶
- 🗑️ **回收站**：删除先进回收站，可恢复 / 彻底删除 / 一键清空
- 📑 **可搜索 PDF**：导出 PDF 时按 OCR 文本框坐标原位内嵌隐形文字层，阅读器中可直接原位框选复制与全文搜索（默认关闭，导出页按需开启）
- 📁 **自定义导出目录**：通过 SAF（Storage Access Framework）选择任意位置（Download、文件管理器自建文件夹等）
- 🔗 系统分享面板分享文件
- 🌗 Material Design 3 UI（自适应深色模式 + Material You 动态取色 + 手动主题切换）

> **优化与新增功能明细**：见 [docs/OPTIMIZATION-2026-11-18.md](./docs/OPTIMIZATION-2026-11-18.md) 与 [docs/OPTIMIZATION-2026-11-03.md](./docs/OPTIMIZATION-2026-11-03.md)。

---

## 设计原则

| 原则 | 落地方式 |
|---|---|
| **完全离线** | `AndroidManifest.xml` 中显式 `tools:node="remove"` 掉 `INTERNET` 与 `ACCESS_NETWORK_STATE` 权限，APP 在运行时根本无法访问网络 |
| **零数据收集** | 不嵌入任何分析 SDK、不接 Crashlytics / Firebase / 友盟之类 |
| **隐私优先** | 所有图片、识别结果、数据库都在应用私有目录；导出文件由用户自己控制位置 |
| **可审计** | 整个 codebase 开源、所有依赖都在 `gradle/libs.versions.toml` 集中可见 |

---

## 技术栈

| 维度 | 选择 |
|---|---|
| 平台 | Android 10+ (minSdk 29, targetSdk 35) |
| 语言 / UI | Kotlin + Jetpack Compose + Material 3 |
| 架构 | MVVM + Clean Architecture（data / domain / ui 三层） |
| 依赖注入 | Hilt |
| 本地数据库 | Room |
| 拍照 | CameraX |
| 边缘检测 / 透视矫正 / 去阴影 | OpenCV 4.13（Maven Central 官方包） |
| 中文 OCR | RapidOCR PP-OCRv4（模型已打包，无需联网下载） |
| 英文 OCR | Google ML Kit Text Recognition |
| PDF | Android 原生 `PdfDocument` |
| Word / Excel | 自实现轻量 OOXML Writer（无需 Apache POI） |
| 自定义导出位置 | Android Storage Access Framework |

**APK 体积预估**：debug 包 ~130MB，release 包（开启 R8 压缩与 `.so` 压缩）~46MB。

---

## 目录结构

```
app/src/main/
├─ java/com/scanner/offline/
│  ├─ ScannerApplication.kt               Hilt 入口 + OpenCV 初始化
│  ├─ MainActivity.kt
│  │
│  ├─ ui/                                  表现层（Compose）
│  │  ├─ theme/                            Material 3 主题
│  │  ├─ navigation/                       NavHost / 路由
│  │  ├─ AppRoot.kt                        底部导航宿主
│  │  └─ screen/
│  │     ├─ home/         文档库
│  │     ├─ tools/        工具箱
│  │     ├─ me/           我的 / 设置（导出目录配置）
│  │     ├─ camera/       拍照
│  │     ├─ crop/         边缘 + 透视裁剪
│  │     ├─ edit/         矩形裁剪 / 翻转另存为
│  │     ├─ filter/       滤镜
│  │     ├─ ocr/          OCR 识别
│  │     ├─ document/     文档详情
│  │     └─ export/       导出 / 格式转换
│  │
│  ├─ domain/                              业务层
│  │  ├─ model/           Document / Page / OcrResult / Language ...
│  │  ├─ repository/      仓储接口
│  │  └─ usecase/         单一目的用例（扫描保存 / OCR / 导出 ...）
│  │
│  ├─ data/                                数据层
│  │  ├─ db/              Room（DocumentEntity / PageEntity / DAO）
│  │  ├─ repository/      DocumentRepositoryImpl
│  │  └─ storage/         StorageManager / ExportPreferences / ExportSink
│  │
│  ├─ engine/                              核心引擎（可独立替换）
│  │  ├─ ocr/             OcrEngine 抽象 + ML Kit + RapidOCR + 路由工厂
│  │  ├─ image/           边缘检测 / 透视矫正 / 滤镜 / 矩形裁剪翻转
│  │  └─ export/          PDF / OOXML / 图片格式
│  │
│  ├─ di/                                  Hilt Modules
│  └─ util/                                Bitmap / 时间 / 分享
│
└─ res/                                    Android 资源
```

---

## 快速开始

详细环境搭建步骤请见 [SETUP.md](./SETUP.md)。简版三步：

1. 安装 **JDK 17** + **Android Studio Hedgehog (2023.1.1)** 或更新版
2. Android Studio 打开本项目，等待 Gradle 自动同步（首次约 5–15 分钟，依赖约 200MB）
3. 接 Android 10+ 真机或开模拟器，点 Run

---

## OCR 引擎说明

```
用户选 "自动" 时的路由策略（OcrEngineFactory）：

suspend fun recognize(bitmap, AUTO):
    1) 先用 ML Kit 拉丁文识别一次
    2) 如果结果中 ASCII 占比 < 50%（说明文档主体是中文），
       再用 RapidOCR 中文识别一次，取字数更多的结果
    3) 否则直接返回 ML Kit 结果

用户手动选 "中文" → RapidOCR
用户手动选 "英文" → ML Kit
```

**扩展新语言**（例如日语、韩语）：

1. 在 `domain/model/Models.kt` 的 `Language` 枚举中增加
2. 在 `OcrEngineFactory.engineFor()` 中返回对应实现
3. 添加新的 `OcrEngine` 实现类（或在已有引擎里加 Recognizer）

UI 完全不需要改动。

---

## 自定义导出目录

进入 APP 底部导航的「我的」→ 点「选择导出目录」，会弹出系统目录选择器（SAF），可以选择手机上任意位置（包括 `Download/`、`Documents/`、SD 卡、其它已挂载的存储）。

选完后，所有 PDF / Word / Excel / 图片导出都会写到该目录。点「恢复默认」即可回到应用私有目录。

实现要点：
- 通过 `ACTION_OPEN_DOCUMENT_TREE` 拿 tree URI
- 调用 `takePersistableUriPermission` 持久化授权（重启 / 重装后失效需要重新授权）
- `ExportSink` 抽象屏蔽 SAF URI 与本地 File 的差异
- 不需要 `MANAGE_EXTERNAL_STORAGE` 等敏感权限

---

## 离线优势 vs 联网方案

| 维度 | 离线（OffScan） | 联网方案 |
|---|---|---|
| 隐私 | 数据从不离开手机 | 上传服务器 |
| 网络 | 无依赖 | 必须联网 |
| 成本 | 一次性 APK 体积 | 持续 API 调用 |
| 速度 | 取决于手机算力 | 取决于网络往返 |
| 功能 | 模型受限于本地体积 | 可调用大模型 |

---

## 开源协议

本项目以 **[Apache License 2.0](./LICENSE)** 协议发布。

- 你可以自由地：使用 / 复制 / 修改 / 合并 / 发布 / 分发 / 再许可 / 商用
- 你必须：保留版权与许可声明（见 `LICENSE` / `NOTICE`），并在分发修改版时声明已做出修改

详细的第三方依赖许可清单见 [THIRD_PARTY_LICENSES.md](./THIRD_PARTY_LICENSES.md)。

---

## 商标声明

> OffScan 是一个独立的开源项目，**与任何商业文档扫描产品（包括但不限于 CamScanner / 扫描全能王）均无任何关联、隶属或合作关系**。
> 项目名 "OffScan" 系作者自创，刻意避免使用任何已注册商标的字样组合。

---

## 贡献

欢迎贡献代码 / 修 Bug / 提 issue / 给 star。请先看 [CONTRIBUTING.md](./CONTRIBUTING.md) 了解贡献流程。

参与项目即表示你认可项目的 [行为准则](./CODE_OF_CONDUCT.md)。

### 维护者文档

- [docs/RELEASE_SIGNING.md](./docs/RELEASE_SIGNING.md) — 配置 release APK 签名 CI（如何生成 keystore + GitHub Secrets）

---

## 相关链接

- 上游 OCR 模型：[PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) · [RapidOCR4j-Android](https://github.com/hzkitty/RapidOCR4j-Android)
- 计算机视觉：[OpenCV](https://opencv.org/)
- Google 在端侧机器学习：[ML Kit](https://developers.google.com/ml-kit)
