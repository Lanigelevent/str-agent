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
