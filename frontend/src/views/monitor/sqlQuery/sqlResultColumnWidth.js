/** 结果表列宽估算字号（与 .result-table 单元格一致）。 */
export const RESULT_TABLE_FONT_SIZE = 12

/** 单元格左右内边距与边框余量。 */
export const RESULT_COL_CELL_PADDING = 18

/** 列宽下限。 */
export const RESULT_COL_MIN_WIDTH = 48

/** 列宽上限。 */
export const RESULT_COL_MAX_WIDTH = 320

/** 列头加粗时的宽度系数（与 .result-col-header font-weight: 600 一致）。 */
export const RESULT_COL_HEADER_BOLD_FACTOR = 1.15

/** 列头额外留白，保证列名完整展示。 */
export const RESULT_COL_HEADER_EXTRA_PADDING = 24

/** 估算文本在结果表格中的显示宽度。 */
export function estimateResultTextWidth(text, fontSize = RESULT_TABLE_FONT_SIZE) {
  if (!text) return 0
  let width = 0
  for (const ch of String(text)) {
    width += ch.charCodeAt(0) > 255 ? fontSize + 2 : Math.ceil(fontSize * 0.65)
  }
  return width
}

/** 估算列头文本宽度（加粗 + 额外留白）。 */
export function estimateResultHeaderWidth(colName) {
  const textWidth = Math.ceil(estimateResultTextWidth(colName) * RESULT_COL_HEADER_BOLD_FACTOR)
  return textWidth + RESULT_COL_HEADER_EXTRA_PADDING
}

/**
 * 根据列名与当前页行数据估算列宽。
 * 列宽下限必须能完整展示列名，单元格内容过长时再按上限截断展示。
 */
export function computeResultColumnWidth(colName, rows, formatCell) {
  const format = formatCell || (value => (value == null ? '' : String(value)))
  let contentMaxWidth = 0
  for (const row of rows || []) {
    const text = format(row[colName])
    contentMaxWidth = Math.max(contentMaxWidth, estimateResultTextWidth(text))
  }
  const headerMinWidth = estimateResultHeaderWidth(colName)
  const contentWidth = Math.max(
    RESULT_COL_MIN_WIDTH,
    contentMaxWidth + RESULT_COL_CELL_PADDING
  )
  return Math.min(RESULT_COL_MAX_WIDTH, Math.max(headerMinWidth, contentWidth))
}

/** 生成 el-table-column 的 min-width 绑定（列名必须完整可见）。 */
export function resolveResultColumnProps(colName, rows, formatCell) {
  return { minWidth: computeResultColumnWidth(colName, rows, formatCell) }
}
