# 审阅质量基准（R-20）

本目录预留给 30 份脱敏真实材料（10 docx / 10 xlsx / 5 pptx / 5 PDF/图片/链接）。
当前仓库**包含 39 份公开真实材料的来源清单与标注**（10 docx / 12 xlsx / 5 pptx / 12 pdf（含 9 份实用政府/项目材料：联邦预算 PDF/XLSX、世界银行 PAD、市议会纪要），
Apache POI / PDFBox 测试语料，Apache-2.0）；二进制按 `manifest.jsonl` 现取，不入库。

真实材料评分卡：`host/src/test/.../ReviewRealMaterialsQualityTest.kt` 读取
`manifest.jsonl` + `labels.jsonl`，在 30 份材料上计算 blocker+major precision/recall
与 false blocker。标注由人工按材料已知特征 + 首轮引擎发现建立，是**规则回归基线**，
不是独立双盲标注。合成回归仍由 `bench/.../ReviewQualityBenchTest.kt` 保留：
clean / 合计不一致 / 隐藏行 / 修订四类，计算 blocker+major precision/recall 与
false blocker。它是规则回归基线，**不冒充真实材料 precision**。

重新下载材料：`python scripts/review-quality.py --fetch`（或按 manifest 的 API URL 逐份取）。
真实材料扩展约定：

1. 每份材料放 `fixtures/review-quality/materials/`，附 `labels.jsonl`：
   `{"file":"a.docx","expected":["num-total-1-1","table-hidden-rows-1"]}`。
2. 期望只标 blocker/major；minor/info 不计入 precision/recall。
3. 目标：precision ≥80%、number trace recall ≥90%、false blocker = 0。


## 私有知识库抽样（仅本地，不入库）

从 `D:\知识库源文件` 以**只读复制**方式抽取 30 份匿名样本：

- 10 docx / 8 xlsx / 5 pptx / 7 pdf；
- 覆盖市政工程、房地产、水利、测绘、能源、轨道交通、农业、全国/地方标准；
- 复制为 `materials/kb-private/kb-001.ext ...`，逐份校验 SHA-256；源文件 30/30 未变化；
- 本地清单 `private-kb/manifest.local.jsonl` 与标注 `private-kb/labels.local.jsonl` 被 `.gitignore` 排除；
- `ReviewPrivateKbQualityTest` 在样本存在时运行，缺失时 SKIP。

本地评分：30/30 份解析，precision=1.000、recall=1.000、falseBlocker=0。
标注是按材料已知特征 + 首轮引擎发现建立的回归基线，不是独立双盲标注。
