## OrzRepacker

### 常用命令

| 命令 | 说明 |
|------|------|
| `make` | 显示命令帮助 |
| `make dev` | 同时启动前端和后端开发服务器 |
| `make dev-backend` | 仅启动后端，堆内存上限 8 GB |
| `make dev-frontend` | 仅启动前端 |
| `make build` | 构建前端、编译并加密 JAR |
| `make windows` | 构建 Windows x64 发行包 |
| `make mac` | 构建 macOS Apple Silicon 发行包 |
| `make package` | 同时构建上述两个发行包，前端和 JAR 只构建一次 |
| `make run` | 运行已构建的 JAR |
| `make clean` | 清理构建产物，保留项目外的 JRE 缓存 |

构建需要 Java 21、Node.js、Yarn、Python 3.9+ 和 curl。macOS 上可以组装 Windows 发行包。
`./mvnw package` 只生成 JAR；制作可分发的 ZIP 请使用 `make windows`、`make mac` 或 `make package`。

### 发行包

`make package` 生成：

- `target/dist/OrzRepacker-windows-x64.zip`：完整解压后双击 `OrzRepacker.bat`。
- `target/dist/OrzRepacker-macos-aarch64.zip`：适用于 M 系列 Mac，完整解压后双击 `OrzRepacker.command`。

每个包包含同一份加密 JAR、对应平台的 Java 21 JRE，以及启动脚本。启动脚本自动设置工作目录并加载 ClassFinal 解密代理。
用户无需另装 Java；请使用脚本启动，直接双击加密 JAR 会提示密码错误。

打包脚本根据 `scripts/runtimes.json` 中固定的官方 Temurin 下载地址和 SHA-256 获取 JRE。
首次打包自动下载，之后复用校验通过的缓存；缓存位于 `~/.cache/orange-wz/runtimes/`，JRE 文件不存入项目或 Git。
临时解压目录在打包结束后清理，JRE 仅包含在最终发行 ZIP 中。
更新 Java 版本时，应同时更新下载地址及官方 SHA-256。

如果 JAR 已构建好，只想重新组装 ZIP，可直接执行：

```bash
python3 scripts/package.py windows
python3 scripts/package.py mac
python3 scripts/package.py all
```

可使用 `--jar`、`--output`、`--cache` 指定加密 JAR、输出目录和缓存目录。

### I18n 多语言配置

在启动脚本所在目录创建 `config.ini`：

```ini
# zh_CN / en_US
language = zh_CN
```

### 发布流程

1. 更新 `application.properties` 中的版本配置。
2. 执行 `make package`。
3. 分别在 Windows x64 和 Apple Silicon Mac 上验证启动、打开 WZ、图片预览及导出。
4. 分发对应平台的完整 ZIP。
