<template>
  <div class="auth-bindings-container" v-loading="listLoading">
    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="binding-tip"
      title="同一账号可绑定多种登录方式互通登录；为防账号锁死，系统强制至少保留一种可用登录方式。"
    />

    <el-table :data="channelRows" border style="width: 100%">
      <el-table-column label="登录方式" width="160">
        <template #default="{ row }">
          <span class="channel-title">{{ row.label }}</span>
        </template>
      </el-table-column>

      <el-table-column label="绑定状态" width="120" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.binding" type="success" effect="light">已绑定</el-tag>
          <el-tag v-else type="info" effect="plain">未绑定</el-tag>
        </template>
      </el-table-column>

      <el-table-column label="账号 / 脱敏标识" min-width="220">
        <template #default="{ row }">
          <template v-if="row.binding">
            <span class="principal-text">{{ row.binding.maskedPrincipal || '-' }}</span>
            <span v-if="row.binding.nickname" class="nickname-text">（{{ row.binding.nickname }}）</span>
          </template>
          <span v-else class="unbound-text">{{ row.emptyHint }}</span>
        </template>
      </el-table-column>

      <el-table-column label="绑定时间" width="175" align="center">
        <template #default="{ row }">
          <span>{{ formatBoundTime(row.binding && row.binding.boundAt) }}</span>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="210" align="center" fixed="right">
        <template #default="{ row }">
          <template v-if="row.channel === 'password'">
            <el-button
              v-if="!row.binding"
              type="primary"
              link
              @click="openPasswordDialog"
            >
              设置登录密码
            </el-button>
            <span v-else class="hint-muted">请在「修改密码」中修改</span>
          </template>

          <template v-else-if="row.channel === 'wechat-mp'">
            <el-button
              type="primary"
              link
              :loading="wechatLoading"
              @click="handleBindWechat"
            >
              {{ row.binding ? '换绑微信' : '绑定微信' }}
            </el-button>
            <el-tooltip
              v-if="row.binding"
              content="至少保留一种可用登录方式"
              :disabled="row.binding.removable"
              placement="top"
            >
              <span>
                <el-button
                  type="danger"
                  link
                  :disabled="!row.binding.removable"
                  @click="handleUnbind(row)"
                >
                  解绑
                </el-button>
              </span>
            </el-tooltip>
          </template>

          <template v-else>
            <el-button
              type="primary"
              link
              @click="openChallengeDialog(row.channel)"
            >
              {{ row.binding ? '换绑' : '立即绑定' }}
            </el-button>
            <el-tooltip
              v-if="row.binding"
              content="至少保留一种可用登录方式"
              :disabled="row.binding.removable"
              placement="top"
            >
              <span>
                <el-button
                  type="danger"
                  link
                  :disabled="!row.binding.removable"
                  @click="handleUnbind(row)"
                >
                  解绑
                </el-button>
              </span>
            </el-tooltip>
          </template>
        </template>
      </el-table-column>
    </el-table>

    <!-- 绑定 / 换绑 手机短信或邮箱弹窗 -->
    <el-dialog
      v-model="challengeDialog.visible"
      :title="challengeDialog.channel === 'sms' ? '绑定手机号码' : '绑定邮箱账号'"
      width="430px"
      append-to-body
      @closed="resetChallengeForm"
    >
      <el-form
        ref="challengeFormRef"
        :model="challengeForm"
        :rules="challengeRules"
        label-width="85px"
      >
        <el-form-item
          :label="challengeDialog.channel === 'sms' ? '手机号码' : '邮箱地址'"
          prop="principal"
        >
          <el-input
            v-model="challengeForm.principal"
            :placeholder="challengeDialog.channel === 'sms' ? '请输入 11 位手机号' : '请输入邮箱地址'"
            clearable
          />
        </el-form-item>
        <el-form-item label="验证码" prop="credential">
          <div class="code-row">
            <el-input
              v-model="challengeForm.credential"
              placeholder="请输入验证码"
              maxlength="8"
              clearable
            />
            <el-button
              type="primary"
              plain
              :loading="challengeDialog.sending"
              :disabled="challengeDialog.cooldown > 0"
              @click="handleSendBindCode"
            >
              {{ challengeDialog.cooldown > 0 ? `${challengeDialog.cooldown}s 后重发` : '获取验证码' }}
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="challengeDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="challengeDialog.submitting" @click="submitChallengeBind">
          确认绑定
        </el-button>
      </template>
    </el-dialog>

    <!-- 免密注册账号首次设置密码弹窗 -->
    <el-dialog
      v-model="pwdDialog.visible"
      title="首次设置登录密码"
      width="440px"
      append-to-body
      @closed="resetPasswordForm"
    >
      <el-form
        ref="pwdFormRef"
        :model="pwdForm"
        :rules="pwdRules"
        label-width="85px"
      >
        <el-form-item label="登录账号">
          <el-input :model-value="user && user.userName" disabled />
        </el-form-item>
        <el-form-item label="新密码" prop="newPassword" :rules="infoPwdValidator">
          <el-input
            v-model="pwdForm.newPassword"
            type="password"
            show-password
            placeholder="请输入新密码"
          />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input
            v-model="pwdForm.confirmPassword"
            type="password"
            show-password
            placeholder="请再次输入新密码"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="pwdDialog.submitting" @click="submitInitialPassword">
          确认设置
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, getCurrentInstance, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { JSEncrypt } from 'jsencrypt'
import { getPublicKey, getOAuthAuthorizeUrl, sendChallengeCode } from '@/api/login'
import { getAuthBindings, bindAuthChannel, unbindAuthChannel } from '@/api/system/user'
import { usePasswordRule } from '@/utils/passwordRule'
import useUserStore from '@/store/modules/user'

const OAUTH_MODE_STORAGE_KEY = 'multi_auth_oauth_mode'

const props = defineProps({
  user: {
    type: Object,
    default: () => ({})
  }
})

const emit = defineEmits(['updated'])
const { proxy } = getCurrentInstance()
const { infoPwdValidator } = usePasswordRule()
const userStore = useUserStore()

const listLoading = ref(false)
const wechatLoading = ref(false)
const bindings = ref([])

const channelDefinitions = [
  { channel: 'password', label: '账号密码', emptyHint: '未设置（当前为免密账号）' },
  { channel: 'sms', label: '手机短信', emptyHint: '未绑定手机号' },
  { channel: 'email', label: '邮箱验证', emptyHint: '未绑定邮箱' },
  { channel: 'wechat-mp', label: '微信公众号', emptyHint: '未绑定微信账号' }
]

const channelRows = computed(() => {
  return channelDefinitions.map(def => ({
    ...def,
    binding: bindings.value.find(item => item.channel === def.channel) || null
  }))
})

const challengeDialog = reactive({
  visible: false,
  channel: 'sms',
  sending: false,
  submitting: false,
  cooldown: 0
})
const challengeForm = reactive({
  principal: '',
  credential: ''
})
const challengeFormRef = ref(null)
let cooldownTimer = null

const challengeRules = computed(() => {
  const principalRule = challengeDialog.channel === 'sms'
    ? [
        { required: true, message: '请输入手机号码', trigger: 'blur' },
        { pattern: /^(1[3-9]\d{9}|\+[1-9]\d{6,14})$/, message: '请输入正确的手机号码格式', trigger: 'blur' }
      ]
    : [
        { required: true, message: '请输入邮箱地址', trigger: 'blur' },
        { type: 'email', message: '请输入正确的邮箱地址', trigger: ['blur', 'change'] }
      ]
  return {
    principal: principalRule,
    credential: [{ required: true, message: '请输入验证码', trigger: 'blur' }]
  }
})

const pwdDialog = reactive({
  visible: false,
  submitting: false
})
const pwdForm = reactive({
  newPassword: '',
  confirmPassword: ''
})
const pwdFormRef = ref(null)

const validateConfirmPassword = (rule, value, callback) => {
  if (!value) {
    callback(new Error('请再次输入新密码'))
  } else if (value !== pwdForm.newPassword) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const pwdRules = {
  confirmPassword: [{ required: true, validator: validateConfirmPassword, trigger: 'blur' }]
}

async function fetchBindings() {
  listLoading.value = true
  try {
    const res = await getAuthBindings()
    bindings.value = Array.isArray(res.data) ? res.data : []
  } finally {
    listLoading.value = false
  }
}

function formatBoundTime(isoTime) {
  if (!isoTime) {
    return '-'
  }
  const date = new Date(isoTime)
  if (Number.isNaN(date.getTime())) {
    return String(isoTime)
  }
  const pad = num => String(num).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function openChallengeDialog(channel) {
  challengeDialog.channel = channel
  challengeDialog.visible = true
}

function resetChallengeForm() {
  challengeForm.principal = ''
  challengeForm.credential = ''
  clearCooldownTimer()
  challengeDialog.cooldown = 0
  if (challengeFormRef.value) {
    challengeFormRef.value.clearValidate()
  }
}

function startCooldown(seconds) {
  clearCooldownTimer()
  challengeDialog.cooldown = seconds
  cooldownTimer = setInterval(() => {
    if (challengeDialog.cooldown <= 1) {
      challengeDialog.cooldown = 0
      clearCooldownTimer()
    } else {
      challengeDialog.cooldown -= 1
    }
  }, 1000)
}

function clearCooldownTimer() {
  if (cooldownTimer) {
    clearInterval(cooldownTimer)
    cooldownTimer = null
  }
}

function handleSendBindCode() {
  if (!challengeFormRef.value) {
    return
  }
  challengeFormRef.value.validateField('principal', async valid => {
    if (!valid) {
      return
    }
    challengeDialog.sending = true
    try {
      await sendChallengeCode(challengeDialog.channel, challengeForm.principal.trim(), 'bind')
      ElMessage.success('验证码已发送，请查收')
      startCooldown(60)
    } finally {
      challengeDialog.sending = false
    }
  })
}

function submitChallengeBind() {
  if (!challengeFormRef.value) {
    return
  }
  challengeFormRef.value.validate(async valid => {
    if (!valid) {
      return
    }
    challengeDialog.submitting = true
    try {
      await bindAuthChannel({
        channel: challengeDialog.channel,
        principal: challengeForm.principal.trim(),
        credential: challengeForm.credential.trim()
      })
      proxy.$modal.msgSuccess('绑定成功')
      challengeDialog.visible = false
      await fetchBindings()
      emit('updated')
    } finally {
      challengeDialog.submitting = false
    }
  })
}

function openPasswordDialog() {
  pwdDialog.visible = true
}

function resetPasswordForm() {
  pwdForm.newPassword = ''
  pwdForm.confirmPassword = ''
  if (pwdFormRef.value) {
    pwdFormRef.value.clearValidate()
  }
}

async function encryptPassword(rawPassword) {
  const { data } = await getPublicKey()
  const { uuid, publicKey, enabled } = data || {}
  const isEnabled = enabled === true || enabled === 'true'
  if (!isEnabled) {
    return {
      encryptedPassword: rawPassword,
      encrypted: false,
      rsaUuid: null
    }
  }
  const encryptor = new JSEncrypt()
  encryptor.setPublicKey(publicKey)
  const cipher = encryptor.encrypt(rawPassword)
  if (!cipher) {
    throw new Error('密码加密失败，请重试')
  }
  return {
    encryptedPassword: cipher,
    encrypted: true,
    rsaUuid: uuid
  }
}

function submitInitialPassword() {
  if (!pwdFormRef.value) {
    return
  }
  pwdFormRef.value.validate(async valid => {
    if (!valid) {
      return
    }
    pwdDialog.submitting = true
    try {
      const { encryptedPassword, encrypted, rsaUuid } = await encryptPassword(pwdForm.newPassword)
      await bindAuthChannel({
        channel: 'password',
        principal: props.user && props.user.userName,
        credential: encryptedPassword,
        extras: {
          encrypted,
          rsaUuid
        }
      })
      proxy.$modal.msgSuccess('登录密码设置成功')
      pwdDialog.visible = false
      await fetchBindings()
      emit('updated')
      userStore.getInfo().catch(() => {})
    } finally {
      pwdDialog.submitting = false
    }
  })
}

async function handleBindWechat() {
  if (wechatLoading.value) {
    return
  }
  wechatLoading.value = true
  try {
    sessionStorage.setItem(OAUTH_MODE_STORAGE_KEY, 'bind')
    const redirectUri = `${window.location.origin}/auth/callback/wechat-mp`
    const res = await getOAuthAuthorizeUrl('wechat-mp', redirectUri)
    const authorizeUrl = res && res.data && res.data.authorizeUrl
    if (!authorizeUrl) {
      sessionStorage.removeItem(OAUTH_MODE_STORAGE_KEY)
      ElMessage.error('未获取到微信授权跳转地址')
      wechatLoading.value = false
      return
    }
    window.location.href = authorizeUrl
  } catch (err) {
    sessionStorage.removeItem(OAUTH_MODE_STORAGE_KEY)
    wechatLoading.value = false
  }
}

function handleUnbind(row) {
  ElMessageBox.confirm(`确认解绑「${row.label}」吗？解绑后将无法再通过该方式登录。`, '解绑确认', {
    confirmButtonText: '确认解绑',
    cancelButtonText: '取消',
    type: 'warning'
  })
    .then(async () => {
      await unbindAuthChannel(row.channel, (row.binding && row.binding.appKey) || 'default')
      proxy.$modal.msgSuccess('解绑成功')
      await fetchBindings()
      emit('updated')
    })
    .catch(() => {})
}

onMounted(() => {
  fetchBindings()
})

onBeforeUnmount(() => {
  clearCooldownTimer()
})
</script>

<style scoped lang="scss">
.auth-bindings-container {
  .binding-tip {
    margin-bottom: 16px;
  }

  .channel-title {
    font-weight: 500;
    color: #303133;
  }

  .principal-text {
    color: #303133;
    font-family: monospace;
  }

  .nickname-text,
  .unbound-text,
  .hint-muted {
    color: #909399;
    font-size: 13px;
  }

  .code-row {
    display: flex;
    width: 100%;
    gap: 10px;
  }
}
</style>
