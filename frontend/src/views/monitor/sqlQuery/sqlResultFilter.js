/**
 * 结果集 Navicat 风格筛选：表达式构建与客户端匹配。
 */

/** 将单元格值格式化为筛选比较用字符串。 */
function normalizeCellValue(value) {
  if (value == null) {
    return null
  }
  if (value instanceof Date) {
    return value.toISOString()
  }
  return String(value)
}

/** 解析筛选字面量：'text'、数字或 NULL。 */
function parseFilterLiteral(raw) {
  const text = (raw || '').trim()
  if (!text || /^NULL$/i.test(text)) {
    return null
  }
  if (text.startsWith("'")) {
    if (!text.endsWith("'") || text.length < 2) {
      throw new Error('字符串字面量未闭合')
    }
    return text.slice(1, -1).replace(/''/g, "'")
  }
  if (/^-?\d+(\.\d+)?$/.test(text)) {
    return Number(text)
  }
  throw new Error(`无法解析字面量: ${text}`)
}

/** SQL LIKE 模式转正则（大小写不敏感）。 */
function sqlLikeToRegExp(pattern) {
  let regex = ''
  for (const ch of pattern) {
    if (ch === '%') {
      regex += '.*'
    } else if (ch === '_') {
      regex += '.'
    } else {
      regex += ch.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
    }
  }
  return new RegExp(`^${regex}$`, 'i')
}

/** 在结果列中解析列名（大小写不敏感）。 */
function findColumnKey(row, colName, columnNames) {
  if (Object.prototype.hasOwnProperty.call(row, colName)) {
    return colName
  }
  const lowerName = colName.toLowerCase()
  const matched = (columnNames || []).find(item => item.toLowerCase() === lowerName)
  return matched || colName
}

/** 解析单条筛选条件。 */
function parseSingleCondition(text) {
  const trimmed = (text || '').trim()
  if (!trimmed) {
    return null
  }

  let match = trimmed.match(/^([\w.$#]+)\s+IS\s+NOT\s+NULL\s*$/i)
  if (match) {
    return { column: match[1], operator: 'IS NOT NULL' }
  }

  match = trimmed.match(/^([\w.$#]+)\s+IS\s+NULL\s*$/i)
  if (match) {
    return { column: match[1], operator: 'IS NULL' }
  }

  match = trimmed.match(/^([\w.$#]+)\s+NOT\s+LIKE\s+('(?:[^']|'')*')\s*$/i)
  if (match) {
    return { column: match[1], operator: 'NOT LIKE', operand: parseFilterLiteral(match[2]) }
  }

  match = trimmed.match(/^([\w.$#]+)\s+LIKE\s+('(?:[^']|'')*')\s*$/i)
  if (match) {
    return { column: match[1], operator: 'LIKE', operand: parseFilterLiteral(match[2]) }
  }

  match = trimmed.match(/^([\w.$#]+)\s*(<>|!=|>=|<=|=|>|<)\s*(('(?:[^']|'')*')|NULL|-?\d+(?:\.\d+)?)\s*$/i)
  if (match) {
    const operator = match[2].toUpperCase().replace('!=', '<>')
    return { column: match[1], operator, operand: parseFilterLiteral(match[3]) }
  }

  throw new Error(`无法解析条件: ${trimmed}`)
}

/** 比较两值是否相等（支持数字与字符串）。 */
function isFilterValueEqual(cellValue, operand) {
  if (operand == null) {
    return cellValue == null
  }
  if (cellValue == null) {
    return false
  }
  if (typeof operand === 'number') {
    const num = Number(cellValue)
    return !Number.isNaN(num) && num === operand
  }
  return String(cellValue).toLowerCase() === String(operand).toLowerCase()
}

/** 比较两值大小（优先数值比较）。 */
function compareFilterValues(cellValue, operand) {
  const normalized = normalizeCellValue(cellValue)
  if (normalized == null || operand == null) {
    return null
  }
  const leftNum = Number(normalized)
  const rightNum = Number(operand)
  if (!Number.isNaN(leftNum) && !Number.isNaN(rightNum)) {
    return leftNum - rightNum
  }
  return String(normalized).localeCompare(String(operand), undefined, { sensitivity: 'base' })
}

/** 判断单行是否满足单条条件。 */
function matchSingleCondition(row, condition, columnNames) {
  const colKey = findColumnKey(row, condition.column, columnNames)
  const cellValue = row[colKey]
  const normalized = normalizeCellValue(cellValue)

  switch (condition.operator) {
    case 'IS NULL':
      return cellValue == null || normalized === ''
    case 'IS NOT NULL':
      return cellValue != null && normalized !== ''
    case 'LIKE':
      if (normalized == null) {
        return false
      }
      return sqlLikeToRegExp(condition.operand).test(normalized)
    case 'NOT LIKE':
      if (normalized == null) {
        return true
      }
      return !sqlLikeToRegExp(condition.operand).test(normalized)
    case '=':
      return isFilterValueEqual(cellValue, condition.operand)
    case '<>':
      return !isFilterValueEqual(cellValue, condition.operand)
    case '>': {
      const diff = compareFilterValues(cellValue, condition.operand)
      return diff != null && diff > 0
    }
    case '<': {
      const diffLt = compareFilterValues(cellValue, condition.operand)
      return diffLt != null && diffLt < 0
    }
    case '>=': {
      const diffGe = compareFilterValues(cellValue, condition.operand)
      return diffGe != null && diffGe >= 0
    }
    case '<=': {
      const diffLe = compareFilterValues(cellValue, condition.operand)
      return diffLe != null && diffLe <= 0
    }
    default:
      return true
  }
}

/** 将筛选表达式拆分为条件与 AND/OR 连接符。 */
function tokenizeFilterExpression(expr) {
  const tokens = []
  let index = 0
  while (index < expr.length) {
    while (index < expr.length && /\s/.test(expr[index])) {
      index += 1
    }
    if (index >= expr.length) {
      break
    }

    const rest = expr.slice(index)
    if (/^AND\b/i.test(rest)) {
      tokens.push({ type: 'AND' })
      index += 3
      continue
    }
    if (/^OR\b/i.test(rest)) {
      tokens.push({ type: 'OR' })
      index += 2
      continue
    }

    let conditionText = ''
    let inQuote = false
    while (index < expr.length) {
      const ch = expr[index]
      if (ch === "'") {
        inQuote = !inQuote
        conditionText += ch
        index += 1
        continue
      }
      if (!inQuote) {
        const tail = expr.slice(index)
        if (/^AND\b/i.test(tail) || /^OR\b/i.test(tail)) {
          break
        }
      }
      conditionText += ch
      index += 1
    }
    const trimmed = conditionText.trim()
    if (trimmed) {
      tokens.push({ type: 'COND', value: trimmed })
    }
  }
  return tokens
}

/** 构建 Navicat 风格筛选表达式字面量。 */
export function escapeFilterLiteral(value) {
  if (value == null) {
    return 'NULL'
  }
  const text = String(value)
  if (/^-?\d+(\.\d+)?$/.test(text)) {
    return text
  }
  return `'${text.replace(/'/g, "''")}'`
}

/** 构建单条快速筛选条件。 */
export function buildQuickFilterCondition(columnName, operator, value) {
  const column = columnName
  if (operator === 'IS NULL') {
    return `${column} IS NULL`
  }
  if (operator === 'IS NOT NULL') {
    return `${column} IS NOT NULL`
  }
  const literal = escapeFilterLiteral(value)
  if (operator === 'LIKE') {
    return `${column} LIKE ${literal}`
  }
  if (operator === 'NOT LIKE') {
    return `${column} NOT LIKE ${literal}`
  }
  return `${column} ${operator} ${literal}`
}

/** 追加筛选条件（已有表达式时用 AND 连接）。 */
export function appendFilterCondition(currentExpr, nextCondition) {
  const trimmedCurrent = (currentExpr || '').trim()
  const trimmedNext = (nextCondition || '').trim()
  if (!trimmedNext) {
    return trimmedCurrent
  }
  if (!trimmedCurrent) {
    return trimmedNext
  }
  return `${trimmedCurrent} AND ${trimmedNext}`
}

/** 创建结果集筛选匹配器。 */
export function createFilterMatcher(expr, columnNames) {
  const trimmed = (expr || '').trim()
  if (!trimmed) {
    return { match: () => true, error: '' }
  }

  try {
    const tokens = tokenizeFilterExpression(trimmed)
    const orGroups = []
    let currentGroup = []

    tokens.forEach(token => {
      if (token.type === 'OR') {
        orGroups.push(currentGroup)
        currentGroup = []
        return
      }
      if (token.type === 'COND') {
        const condition = parseSingleCondition(token.value)
        if (condition) {
          currentGroup.push(condition)
        }
      }
    })
    orGroups.push(currentGroup)

    const parsedGroups = orGroups
      .map(group => group.filter(Boolean))
      .filter(group => group.length)

    if (!parsedGroups.length) {
      throw new Error('筛选表达式为空')
    }

    return {
      match(row) {
        return parsedGroups.some(group =>
          group.every(condition => matchSingleCondition(row, condition, columnNames))
        )
      },
      error: ''
    }
  } catch (error) {
    return {
      match: () => true,
      error: error.message || '筛选表达式无效'
    }
  }
}

/** 对结果行应用筛选。 */
export function applyResultFilterRows(rows, expr, columnNames) {
  const matcher = createFilterMatcher(expr, columnNames)
  if (matcher.error) {
    return { rows: rows || [], error: matcher.error }
  }
  const sourceRows = rows || []
  if (!expr || !expr.trim()) {
    return { rows: sourceRows, error: '' }
  }
  return {
    rows: sourceRows.filter(row => matcher.match(row)),
    error: ''
  }
}

/** SELECT 尾部子句（ORDER BY / GROUP BY 等）匹配。 */
const SELECT_TAIL_CLAUSE_PATTERN = /\s+(ORDER\s+BY|GROUP\s+BY|HAVING|LIMIT|OFFSET|FETCH\s+(?:FIRST|NEXT)|FOR\s+UPDATE)\b/i

/** 拆分 SELECT 主体与尾部子句，便于插入 WHERE 条件。 */
function splitSelectTailClause(sql) {
  const trimmed = (sql || '').trim()
  const match = trimmed.match(SELECT_TAIL_CLAUSE_PATTERN)
  if (!match || match.index == null) {
    return { head: trimmed, tail: '' }
  }
  return {
    head: trimmed.slice(0, match.index).trim(),
    tail: trimmed.slice(match.index)
  }
}

/**
 * 将客户端筛选条件合并进源 SELECT，生成可执行的完整 SQL。
 * 已有 WHERE 时用 AND 追加；无 WHERE 时新建 WHERE。
 */
export function buildFilteredSelectSql(sourceSql, filterExpr) {
  const sql = (sourceSql || '').trim().replace(/;\s*$/, '')
  const filter = (filterExpr || '').trim()
  if (!sql) {
    return ''
  }
  if (!filter) {
    return sql
  }

  const { head, tail } = splitSelectTailClause(sql)
  const hasWhere = /\bWHERE\b/i.test(head)
  const mergedHead = hasWhere
    ? `${head} AND (${filter})`
    : `${head} WHERE (${filter})`
  return `${mergedHead}${tail}`.trim()
}
