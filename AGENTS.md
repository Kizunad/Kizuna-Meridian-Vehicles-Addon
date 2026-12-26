# 仓库协作约定

- 本仓只放人能上去操作的车船和器械；纯摆设归 Decor。
- 位置只由服务端算，客户端照着补间；碰撞和受击按数据包里的分块。
- 几何、贴图、挂点、器械自己的动作都从模型数据包收进来（`scripts/import_packs.py`），不手改 `assets/meridian_vehicles/vehicle/`。
- 人物动作在 Players-Animation，名字前缀 `vehicle_`；人和器械的动作同一刻起、同样快慢。
- 快慢和力道都读操作的人的身体，不写死。
- 简体中文沟通、文档与注释；公开标识符用英文。文档唯一编辑源为 `docs/wiki/`。
- 未获授权不提交、推送或远端建仓。许可为 PolyForm Noncommercial 1.0.0。
- 构建、测试一律走工作区的 `kz`，不直接运行 `./gradlew`。
