<template>
  <el-tooltip
    :content="tooltipContent || text"
    placement="top"
    :show-after="showAfter"
    :hide-after="0"
    :disabled="!showTooltip || !(tooltipContent || text)"
  >
    <span
      ref="textRef"
      class="result-overflow-text copyable-text"
      :class="[textClass, { 'is-no-ellipsis': !ellipsis }]"
      @mouseenter="updateTooltipState"
      @mouseleave="showTooltip = false"
      @selectstart.prevent
      @dblclick.prevent="handleDblClick"
    >{{ text }}</span>
  </el-tooltip>
</template>

<script setup>
/**
 * 结果表文本：仅在内容被省略时才启用 tooltip；支持双击复制。
 */
const props = defineProps({
  /** 单元格展示文本。 */
  text: {
    type: String,
    default: ''
  },
  /** 悬浮提示内容，默认与 text 相同。 */
  tooltipContent: {
    type: String,
    default: ''
  },
  /** 附加样式类。 */
  textClass: {
    type: [String, Array, Object],
    default: ''
  },
  /** tooltip 延迟（毫秒）。 */
  showAfter: {
    type: Number,
    default: 300
  },
  /** 是否在容器内省略超长文本（列头应关闭）。 */
  ellipsis: {
    type: Boolean,
    default: true
  }
})

const emit = defineEmits(['dblcopy'])

const textRef = ref(null)
const showTooltip = ref(false)

/** 根据 DOM 是否出现省略号决定是否展示 tooltip。 */
function updateTooltipState() {
  const element = textRef.value
  if (!element) {
    showTooltip.value = false
    return
  }
  showTooltip.value = element.scrollWidth > element.clientWidth
}

function handleDblClick(event) {
  emit('dblcopy', props.text, event)
}
</script>

<style scoped lang="scss">
.result-overflow-text {
  display: block;
  width: 100%;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;

  &.is-no-ellipsis {
    width: auto;
    max-width: none;
    overflow: visible;
    text-overflow: clip;
  }
}
</style>
