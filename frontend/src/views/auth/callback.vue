<template>
  <div class="auth-callback">
    <div class="callback-card">
      <template v-if="loading">
        <h3>{{ isBindMode ? '正在完成账号绑定...' : '正在完成第三方登录...' }}</h3>
        <p class="tip">{{ isBindMode ? '请稍候，正在校验授权信息并绑定至当前账号' : '请稍候，正在校验授权信息并获取登录凭证' }}</p>
      </template>
      <template v-else-if="errorMessage">
        <h3>{{ isBindMode ? '绑定未完成' : '登录未完成' }}</h3>
        <p class="error-tip">{{ errorMessage }}</p>
        <el-button type="primary" @click="handleFallbackNavigation">
          {{ isBindMode ? '返回个人中心' : '返回登录' }}
        </el-button>
      </template>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { oauthCallbackLogin } from '@/api/login'
import { bindAuthChannel } from '@/api/system/user'
import { getToken } from '@/utils/auth'
import useUserStore from '@/store/modules/user'

const REDIRECT_STORAGE_KEY = 'multi_auth_redirect'
const OAUTH_MODE_STORAGE_KEY = 'multi_auth_oauth_mode'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const isBindMode = ref(false)
const loading = ref(true)
const errorMessage = ref('')

function handleFallbackNavigation() {
  if (isBindMode.value) {
    router.replace('/user/profile/authBindings')
    return
  }
  router.replace('/login')
}

onMounted(async () => {
  const channel = route.params.channel
  const code = route.query.code
  const state = route.query.state

  const bindFlag = sessionStorage.getItem(OAUTH_MODE_STORAGE_KEY) === 'bind' && Boolean(getToken())
  isBindMode.value = bindFlag
  if (bindFlag) {
    sessionStorage.removeItem(OAUTH_MODE_STORAGE_KEY)
  }

  if (!channel || !code || !state) {
    loading.value = false
    errorMessage.value = bindFlag
      ? '缺少授权参数（code 或 state），请返回个人中心重试'
      : '缺少授权参数（code 或 state），请重新发起登录'
    return
  }

  try {
    if (bindFlag) {
      await bindAuthChannel({
        channel: String(channel),
        oauthCode: String(code),
        state: String(state)
      })
      ElMessage.success('第三方账号绑定成功')
      router.replace('/user/profile/authBindings')
      return
    }

    const res = await oauthCallbackLogin(String(channel), String(code), String(state))
    const authResult = res.data || {}
    const token = res.token || authResult.token

    if (authResult.status === 'AUTHENTICATED' && token) {
      userStore.setLoginToken(token)
      const savedRedirect = sessionStorage.getItem(REDIRECT_STORAGE_KEY)
      sessionStorage.removeItem(REDIRECT_STORAGE_KEY)
      router.replace(savedRedirect || '/')
      return
    }

    if (authResult.status === 'NEED_BIND_OR_PROFILE') {
      errorMessage.value = '当前微信尚未绑定系统账号，请先绑定账号或开启自动注册后重试'
    } else {
      errorMessage.value = '第三方授权成功，但未获取到有效登录凭证'
    }
  } catch (err) {
    errorMessage.value = (err && err.message) || (bindFlag ? '第三方账号绑定失败，请返回重试' : '第三方授权登录失败，请返回重试')
    ElMessage.error(errorMessage.value)
  } finally {
    loading.value = false
  }
})
</script>

<style lang="scss" scoped>
.auth-callback {
  display: flex;
  justify-content: center;
  align-items: center;
  height: 100%;
  background: #f5f7fa;
}

.callback-card {
  width: 380px;
  padding: 32px 28px;
  background: #ffffff;
  border-radius: 8px;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.08);
  text-align: center;

  h3 {
    margin: 0 0 12px;
    color: #303133;
  }

  .tip {
    margin: 0;
    color: #909399;
    font-size: 14px;
  }

  .error-tip {
    margin: 0 0 20px;
    color: #f56c6c;
    font-size: 14px;
  }
}
</style>
