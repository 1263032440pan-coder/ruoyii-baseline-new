import { autocompletion } from '@codemirror/autocomplete'
import { MySQL, sql } from '@codemirror/lang-sql'

/** 需要优先提示字段名的 SQL 子句。 */
const COLUMN_CLAUSE_KEYWORDS = ['SELECT', 'WHERE', 'ON', 'HAVING', 'ORDER BY', 'GROUP BY', 'SET']

/** MySQL / 通用 SQL 关键字（Navicat 风格补全）。 */
const SQL_KEYWORDS = [
  'SELECT', 'FROM', 'WHERE', 'AND', 'OR', 'NOT', 'IN', 'EXISTS', 'BETWEEN', 'LIKE',
  'IS', 'NULL', 'AS', 'DISTINCT', 'ORDER BY', 'GROUP BY', 'HAVING', 'JOIN', 'INNER JOIN',
  'LEFT JOIN', 'RIGHT JOIN', 'FULL JOIN', 'ON', 'UNION', 'UNION ALL', 'INSERT INTO',
  'UPDATE', 'DELETE FROM', 'SET', 'VALUES', 'CREATE TABLE', 'ALTER TABLE', 'DROP TABLE',
  'COMMIT', 'ROLLBACK', 'WITH', 'EXPLAIN', 'LIMIT', 'OFFSET', 'CASE', 'WHEN', 'THEN', 'ELSE', 'END',
  'COUNT', 'SUM', 'AVG', 'MAX', 'MIN', 'DESC', 'ASC', 'SHOW TABLES', 'SHOW COLUMNS'
]

/**
 * 从 SQL 文本解析 FROM / JOIN 引用的表名（不含 schema 前缀）。
 */
export function extractTableNamesFromSql(sqlText) {
  const tableNames = new Set()
  const pattern = /\b(?:FROM|JOIN)\s+([a-zA-Z_][\w$]*(?:\.[a-zA-Z_][\w$]*)?)/gi
  let match = pattern.exec(sqlText)
  while (match) {
    const rawName = match[1]
    const tableName = rawName.includes('.') ? rawName.split('.').pop() : rawName
    tableNames.add(tableName)
    match = pattern.exec(sqlText)
  }
  return [...tableNames]
}

/**
 * 判断光标处是否应优先提示字段（WHERE / SELECT 列表等），而非表名。
 */
export function resolveSqlCompletionContext(docText, cursorPos) {
  const textBefore = docText.slice(0, cursorPos)
  const upperBefore = textBefore.toUpperCase()

  if (/\b(FROM|JOIN)\s*$/i.test(textBefore)) {
    return 'table'
  }

  const clauseMatches = upperBefore.match(/\b(SELECT|FROM|WHERE|JOIN|ON|ORDER BY|GROUP BY|HAVING|SET)\b/g)
  if (!clauseMatches?.length) {
    return 'unknown'
  }

  const currentClause = clauseMatches[clauseMatches.length - 1]
  if (COLUMN_CLAUSE_KEYWORDS.includes(currentClause)) {
    return 'column'
  }
  if (currentClause === 'FROM' || currentClause === 'JOIN') {
    return 'table'
  }
  return 'unknown'
}

/**
 * 构建 CodeMirror SQL schema（表名 -> 列名，支持 schema 命名空间）。
 */
export function buildSqlSchema(tables, columnCache, schemaName) {
  const tableSchema = {}
  ;(tables || []).forEach(table => {
    const columns = columnCache[table.tableName]
    const columnNames = columns?.length
      ? columns.map(col => ({
        label: col.columnName,
        type: 'property',
        detail: [col.dataType, col.columnComment].filter(Boolean).join(' · ') || undefined
      }))
      : []
    const tableDetail = table.tableComment || '表'
    tableSchema[table.tableName] = {
      self: { label: table.tableName, detail: tableDetail, type: 'class' },
      children: columnNames
    }
  })
  if (schemaName) {
    return { [schemaName]: tableSchema }
  }
  return tableSchema
}

/**
 * SQL 关键字补全源。
 */
export function createKeywordCompletionSource() {
  return context => {
    const word = context.matchBefore(/\w+$/)
    if (!word && !context.explicit) {
      return null
    }
    const prefix = (word ? word.text : '').toUpperCase()
    const from = word ? word.from : context.pos
    const options = SQL_KEYWORDS
      .filter(kw => !prefix || kw.startsWith(prefix) || kw.includes(prefix))
      .slice(0, 40)
      .map(kw => ({
        label: kw,
        type: 'keyword',
        detail: '关键字',
        boost: kw.startsWith(prefix) ? 8 : 3
      }))
    if (!options.length) {
      return null
    }
    return { from, options, validFor: /^\w*$/ }
  }
}

/**
 * 表名补全源（FROM / JOIN 位置）。
 */
export function createTableCompletionSource(tables) {
  const tableList = tables || []
  return context => {
    const docText = context.state.doc.toString()
    const completionContext = resolveSqlCompletionContext(docText, context.pos)
    if (completionContext !== 'table') {
      return null
    }
    const word = context.matchBefore(/\w+$/)
    if (!word && !context.explicit) {
      return null
    }
    const prefix = (word ? word.text : '').toLowerCase()
    const from = word ? word.from : context.pos
    const options = tableList
      .filter(table => !prefix || table.tableName.toLowerCase().startsWith(prefix))
      .slice(0, 60)
      .map(table => ({
        label: table.tableName,
        type: 'class',
        detail: table.tableComment || '表',
        boost: table.tableName.toLowerCase().startsWith(prefix) ? 10 : 5
      }))
    if (!options.length) {
      return null
    }
    return { from, options, validFor: /^\w*$/ }
  }
}

/**
 * 根据 FROM / JOIN 表与当前子句，补全 WHERE / SELECT 等位置的字段名。
 */
export function createContextColumnCompletionSource(tables, columnCache, fetchTableColumns) {
  return async context => {
    const docText = context.state.doc.toString()
    const completionContext = resolveSqlCompletionContext(docText, context.pos)
    if (completionContext !== 'column') {
      return null
    }

    const word = context.matchBefore(/\w+$/)
    if (!word && !context.explicit) {
      return null
    }

    const referencedTables = extractTableNamesFromSql(docText)
    if (!referencedTables.length) {
      return null
    }

    const prefix = word ? word.text.toLowerCase() : ''
    const from = word ? word.from : context.pos
    const options = []
    const seenLabels = new Set()

    for (const tableName of referencedTables) {
      let columns = columnCache[tableName]
      if (!columns?.length && fetchTableColumns) {
        try {
          columns = await fetchTableColumns(tableName)
        } catch {
          columns = []
        }
      }
      if (!columns?.length) {
        continue
      }

      columns.forEach(col => {
        const columnName = col.columnName
        const lowerName = columnName.toLowerCase()
        if (prefix && !lowerName.startsWith(prefix) && !lowerName.includes(prefix)) {
          return
        }
        if (seenLabels.has(columnName)) {
          return
        }
        seenLabels.add(columnName)

        const columnDetail = [col.dataType, col.columnComment].filter(Boolean).join(' · ')
        options.push({
          label: columnName,
          type: 'property',
          detail: columnDetail ? `${tableName} · ${columnDetail}` : tableName,
          boost: lowerName.startsWith(prefix) ? 10 : lowerName.includes(prefix) ? 6 : 1
        })
      })
    }

    if (!options.length) {
      return null
    }

    options.sort((a, b) => (b.boost || 0) - (a.boost || 0))
    return { from, options, validFor: /^\w*$/ }
  }
}

/**
 * Navicat 风格补全项渲染：左名称 + 右详情。
 */
function renderNavicatCompletionOption(completion, state) {
  const li = document.createElement('li')
  li.className = 'navicat-cm-completion-item'

  const icon = document.createElement('span')
  icon.className = 'navicat-cm-completion-icon'
  if (completion.type === 'keyword') {
    icon.textContent = 'K'
    icon.dataset.kind = 'keyword'
  } else if (completion.type === 'class') {
    icon.textContent = 'T'
    icon.dataset.kind = 'table'
  } else {
    icon.textContent = 'C'
    icon.dataset.kind = 'column'
  }

  const label = document.createElement('span')
  label.className = 'navicat-cm-completion-label'
  label.textContent = completion.label

  const detail = document.createElement('span')
  detail.className = 'navicat-cm-completion-detail'
  detail.textContent = completion.detail || ''

  li.appendChild(icon)
  li.appendChild(label)
  li.appendChild(detail)
  return li
}

/**
 * 创建 SQL 语法高亮、关键字与 schema 补全扩展。
 */
export function createSqlLanguageSupport(tables, columnCache, schemaName, fetchTableColumns) {
  const config = {
    dialect: MySQL,
    upperCaseKeywords: true,
    schema: buildSqlSchema(tables, columnCache, schemaName)
  }
  if (schemaName) {
    config.defaultSchema = schemaName
  }
  return [
    sql(config),
    MySQL.language.data.of({
      autocomplete: createContextColumnCompletionSource(tables, columnCache, fetchTableColumns)
    })
  ]
}

/**
 * 创建自动补全 UI 扩展（Navicat 风格浅色双列面板）。
 */
export function createSqlAutocompleteExtension(tables) {
  return autocompletion({
    activateOnTyping: true,
    maxRenderedOptions: 80,
    defaultKeymap: false,
    override: [
      createKeywordCompletionSource(),
      createTableCompletionSource(tables),
      createContextColumnCompletionSource(tables, {}, null)
    ],
    addToOptions: [{
      render: renderNavicatCompletionOption,
      position: 50
    }]
  })
}

/**
 * 刷新补全扩展中的表清单（编辑器重建时调用）。
 */
export function createSqlAutocompleteExtensionForTables(tables, columnCache, fetchTableColumns) {
  return autocompletion({
    activateOnTyping: true,
    maxRenderedOptions: 80,
    defaultKeymap: false,
    override: [
      createKeywordCompletionSource(),
      createTableCompletionSource(tables),
      createContextColumnCompletionSource(tables, columnCache, fetchTableColumns)
    ],
    addToOptions: [{
      render: renderNavicatCompletionOption,
      position: 50
    }]
  })
}
