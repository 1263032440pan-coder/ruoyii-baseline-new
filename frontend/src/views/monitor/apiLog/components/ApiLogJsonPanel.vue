<template>
  <div class="api-log-json-panel">
    <div class="panel-head">
      <el-icon><Document /></el-icon>
      <span>请求与响应</span>
    </div>

    <div v-if="hasRequestParam" class="json-section">
      <div class="section-head">
        <span>请求参数</span>
        <el-tooltip content="复制请求参数" placement="top">
          <el-button link type="primary" :icon="DocumentCopy" @click="copyText(displayRequestParam, '请求参数')" />
        </el-tooltip>
      </div>
      <pre class="json-block">{{ displayRequestParam }}</pre>
    </div>

    <div v-if="hasResponseBody" class="json-section">
      <div class="section-head">
        <span>响应内容</span>
        <el-tooltip content="复制响应内容" placement="top">
          <el-button link type="primary" :icon="DocumentCopy" @click="copyText(displayResponseBody, '响应内容')" />
        </el-tooltip>
      </div>
      <pre class="json-block">{{ displayResponseBody }}</pre>
    </div>

    <el-empty v-if="!hasRequestParam && !hasResponseBody" description="暂无请求或响应内容" :image-size="64" />
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { ElMessage } from 'element-plus'
import { Document, DocumentCopy } from '@element-plus/icons-vue'

const props = defineProps({
  requestParam: { type: String, default: '' },
  responseBody: { type: String, default: '' }
})

const PLACEHOLDER_SET = new Set(['[NON_JSON]', '[MULTIPART]', '[BINARY]'])

const hasRequestParam = computed(() => !!props.requestParam?.trim())
const hasResponseBody = computed(() => !!props.responseBody?.trim())

function formatText(text) {
  if (!text?.trim()) return ''
  const raw = text.trim()
  if (PLACEHOLDER_SET.has(raw)) return raw
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return text
  }
}

const displayRequestParam = computed(() => formatText(props.requestParam))
const displayResponseBody = computed(() => formatText(props.responseBody))

async function copyText(text, label) {
  if (!text?.trim()) {
    ElMessage.warning(`${label}为空，无法复制`)
    return
  }
  try {
    await navigator.clipboard.writeText(text)
    ElMessage.success(`${label}已复制`)
  } catch {
    const textarea = document.createElement('textarea')
    textarea.value = text
    textarea.style.position = 'fixed'
    textarea.style.opacity = '0'
    document.body.appendChild(textarea)
    textarea.select()
    try {
      document.execCommand('copy')
      ElMessage.success(`${label}已复制`)
    } catch {
      ElMessage.error('复制失败，请手动复制')
    } finally {
      document.body.removeChild(textarea)
    }
  }
}
</script>

<style scoped>
.api-log-json-panel {
  margin-top: 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
}

.panel-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  font-weight: 700;
  color: #0f172a;
  background: #f8fafc;
  border-bottom: 1px solid #e2e8f0;
}

.json-section + .json-section {
  border-top: 1px solid #e2e8f0;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 10px 16px;
  font-weight: 600;
  color: #334155;
  background: #fff;
}

.json-block {
  margin: 0;
  padding: 12px 16px;
  max-height: 420px;
  overflow: auto;
  background: #111827;
  color: #e5e7eb;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.5;
}
</style>
