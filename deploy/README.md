# GitHub 自动部署到 ECS

`.github/workflows/deploy-production.yml` 在代码推送或合并到 `main` 后触发，也可在 GitHub Actions 页面手动运行。PR #6 已经合并；添加工作流不会追溯触发旧提交。

工作流先在 GitHub runner 上检出完整仓库，用 `git bundle` 打包目标提交，再通过 SCP 传到服务器 `/tmp`，在 `/opt/teaching-platform` 执行 `git fetch <bundle>` 与 `git merge --ff-only <sha>`，随后调用 `deploy/auto-deploy.sh`；服务器自身不需要访问 GitHub（避免 HTTPS 拉取时出现 `RPC failed; curl 56 GnuTLS recv error` / `expected flush after ref listing`）。服务器已有旧提交时只传增量 bundle，首次或无法增量时传完整 bundle，传输失败自动重试 3 次。该脚本使用固定 Compose 项目名 `teaching-platform`，保留现有 MySQL 命名卷；识别旧库中 V001–V006 的表结构，避免重放已应用的建表脚本。后续 `backend/src/main/resources/db/**/V*.sql` 中的新迁移会在执行前备份 `teaching` 数据库，并写入 `platform_schema_migrations` 台账。容器重建后检查 `/api/system/health`。

## 配置 GitHub Actions Secrets

在仓库 **Settings → Secrets and variables → Actions → New repository secret** 添加：

| Secret | 值 |
| --- | --- |
| `DEPLOY_HOST` | `47.114.45.114` |
| `DEPLOY_USER` | 当前可 SSH 登录的用户（当前服务器用 `root`） |
| `DEPLOY_PORT` | `22`，可省略 |
| `DEPLOY_SSH_KEY` | 与该用户 `authorized_keys` 匹配的私钥内容 |
| `DEPLOY_KNOWN_HOSTS` | 服务器 SSH 主机公钥对应的 known_hosts 行 |

私钥只放在 GitHub Actions Secret，不要提交到仓库。建议使用单独的部署密钥，不复用个人密钥；当前部署脚本需要 Docker 权限，拥有 Docker 权限的账号实际上能以 root 权限操作服务器。

`DEPLOY_KNOWN_HOSTS` 应先在服务器控制台核对主机公钥指纹，再从可信终端获取相应的 known_hosts 行。工作流启用了严格主机密钥校验，不会在运行中自动信任未核验的主机密钥。

GitHub hosted runner 需要从公网 SSH 到 ECS。安全组必须允许其来源连接 TCP 22。仓库目前的 SSH 规则对所有 IPv4 来源开放，因此可连通但暴露面较大；生产环境更适合配置固定出口或采用受控的 self-hosted runner，再收窄来源。

Secrets 配置完成并将这些文件合入 `main` 后，后续 `main` 提交会自动部署。可以在 Actions 页面手动运行一次验证当前版本。
