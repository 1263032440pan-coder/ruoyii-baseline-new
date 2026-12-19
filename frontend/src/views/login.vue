<template>
  <div class="login">
    <div class="login-form">
      <h3 class="title">{{ title }}</h3>
      <el-tabs v-model="loginMode" stretch class="login-tabs">
        <el-tab-pane label="账号密码登录" name="password">
          <el-form ref="loginRef" :model="loginForm" :rules="loginRules">
            <el-form-item prop="username">
              <el-input
                v-model="loginForm.username"
                type="text"
                size="large"
                auto-complete="off"
                placeholder="账号"
              >
                <template #prefix><svg-icon icon-class="user" class="el-input__icon input-icon" /></template>
              </el-input>
            </el-form-item>
            <el-form-item prop="password">
              <el-input
                v-model="loginForm.password"
                type="password"
                size="large"
                auto-complete="off"
                placeholder="密码"
                @keyup.enter="handleLogin"
              >
                <template #prefix><svg-icon icon-class="password" class="el-input__icon input-icon" /></template>
              </el-input>
            </el-form-item>
            <el-form-item prop="code" v-if="captchaEnabled">
              <el-input
                v-model="loginForm.code"
                size="large"
                auto-complete="off"
                placeholder="验证码"
                style="width: 63%"
                @keyup.enter="handleLogin"
              >
                <template #prefix><svg-icon icon-class="validCode" class="el-input__icon input-icon" /></template>
              </el-input>
              <div class="login-code">
                <img :src="codeUrl" @click="getCode" class="login-code-img"/>
              </div>
            </el-form-item>
            <el-checkbox v-model="loginForm.rememberMe" style="margin:0px 0px 25px 0px;">记住密码</el-checkbox>
            <el-form-item style="width:100%;">
              <el-button
                :loading="loading"
                size="large"
                type="primary"
                style="width:100%;"
                @click.prevent="handleLogin"
              >
                <span v-if="!loading">登 录</span>
                <span v-else>登 录 中...</span>
              </el-button>
              <div style="float: right;" v-if="register">
                <router-link class="link-type" :to="'/register'">立即注册</router-link>
              </div>
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane label="短信登录" name="sms">
          <el-form ref="smsLoginRef" :model="smsForm" :rules="smsRules">
            <el-form-item prop="phone">
              <el-input
                v-model="smsForm.phone"
                type="text"
                size="large"
                auto-complete="off"
                placeholder="请输入手机号"
              >
                <template #prefix><svg-icon icon-class="user" class="el-input__icon input-icon" /></template>
              </el-input>
            </el-form-item>
            <el-form-item prop="code">
              <div class="sms-code-row">
                <el-input
                  v-model="smsForm.code"
                  size="large"
                  auto-complete="off"
                  placeholder="短信验证码"
                  @keyup.enter="handleSmsLogin"
                >
                  <template #prefix><svg-icon icon-class="validCode" class="el-input__icon input-icon" /></template>
                </el-input>
                <el-button
                  size="large"
                  class="sms-send-btn"
                  :loading="smsSending"
                  :disabled="smsCooldown > 0 || smsSending"
                  @click.prevent="handleSendSmsCode"
                >
                  <span v-if="smsCooldown > 0">{{ smsCooldown }}s 后重试</span>
                  <span v-else>获取验证码</span>
                </el-button>
              </div>
            </el-form-item>
            <el-form-item style="width:100%;">
              <el-button
                :loading="smsLoading"
                size="large"
                type="primary"
                style="width:100%;"
                @click.prevent="handleSmsLogin"
              >
                <span v-if="!smsLoading">登 录</span>
                <span v-else>登 录 中...</span>
              </el-button>
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane label="邮箱登录" name="email">
          <el-form ref="emailLoginRef" :model="emailForm" :rules="emailRules">
            <el-form-item prop="email">
              <el-input
                v-model="emailForm.email"
                type="text"
                size="large"
                auto-complete="off"
                placeholder="请输入邮箱地址"
              >
                <template #prefix><svg-icon icon-class="email" class="el-input__icon input-icon" /></template>
              </el-input>
            </el-form-item>
            <el-form-item prop="code">
              <div class="sms-code-row">
                <el-input
                  v-model="emailForm.code"
                  size="large"
                  auto-complete="off"
                  placeholder="邮箱验证码"
                  @keyup.enter="handleEmailLogin"
                >
                  <template #prefix><svg-icon icon-class="validCode" class="el-input__icon input-icon" /></template>
                </el-input>
                <el-button
                  size="large"
                  class="sms-send-btn"
                  :loading="emailSending"
                  :disabled="emailCooldown > 0 || emailSending"
                  @click.prevent="handleSendEmailCode"
                >
                  <span v-if="emailCooldown > 0">{{ emailCooldown }}s 后重试</span>
                  <span v-else>获取验证码</span>
                </el-button>
              </div>
            </el-form-item>
            <el-form-item style="width:100%;">
              <el-button
                :loading="emailLoading"
                size="large"
                type="primary"
                style="width:100%;"
                @click.prevent="handleEmailLogin"
              >
                <span v-if="!emailLoading">登 录</span>
                <span v-else>登 录 中...</span>
              </el-button>
            </el-form-item>
          </el-form>
        </el-tab-pane>
      </el-tabs>
      <div class="wechat-login-box">
        <el-button
          :loading="wechatLoading"
          size="large"
          type="success"
          plain
          style="width:100%;"
          @click.prevent="handleWechatLogin"
        >
          <span v-if="!wechatLoading">微信登录</span>
          <span v-else>正在跳转微信授权...</span>
        </el-button>
      </div>
    </div>
    <!--  底部  -->
    <div class="el-login-footer">
      <span>{{ footerContent }}</span>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount } from 'vue'
import { JSEncrypt } from 'jsencrypt'
import { ElMessage } from 'element-plus'
import { getCodeImg, getPublicKey, getOAuthAuthorizeUrl, sendChallengeCode, multiAuthLogin } from "@/api/login"
import Cookies from "js-cookie"
import { encrypt, decrypt } from "@/utils/jsencrypt"
import useUserStore from '@/store/modules/user'
import defaultSettings from '@/settings'

const title = import.meta.env.VITE_APP_TITLE
const footerContent = defaultSettings.footerContent
const userStore = useUserStore()
const route = useRoute()
const router = useRouter()
const { proxy } = getCurrentInstance()

const loginForm = ref({
  username: "", // 请更改复杂账号
  password: "", // 请更改复杂密码
  rememberMe: false,
  code: "",
  uuid: ""
})

const loginRules = {
  username: [{ required: true, trigger: "blur", message: "请输入您的账号" }],
  password: [{ required: true, trigger: "blur", message: "请输入您的密码" }],
  code: [{ required: true, trigger: "change", message: "请输入验证码" }]
}

const codeUrl = ref("")
const loading = ref(false)
const wechatLoading = ref(false)
const loginMode = ref("password")
const smsForm = ref({
  phone: "",
  code: ""
})
const smsRules = {
  phone: [
    { required: true, trigger: "blur", message: "请输入手机号" },
    { pattern: /^(1[3-9]\d{9}|\+[1-9]\d{6,14})$/, trigger: "blur", message: "请输入正确的手机号格式" }
  ],
  code: [{ required: true, trigger: "blur", message: "请输入短信验证码" }]
}
const smsSending = ref(false)
const smsLoading = ref(false)
const smsCooldown = ref(0)
let smsTimer = null
const emailForm = ref({
  email: "",
  code: ""
})
const emailRules = {
  email: [
    { required: true, trigger: "blur", message: "请输入邮箱地址" },
    { type: "email", trigger: ["blur", "change"], message: "请输入正确的邮箱格式" }
  ],
  code: [{ required: true, trigger: "blur", message: "请输入邮箱验证码" }]
}
const emailSending = ref(false)
const emailLoading = ref(false)
const emailCooldown = ref(0)
let emailTimer = null
// 验证码开关
const captchaEnabled = ref(true)
// 注册开关
const register = ref(false)
const redirect = ref(undefined)

watch(route, (newRoute) => {
    redirect.value = newRoute.query && newRoute.query.redirect
}, { immediate: true })

/**
 * RSA 加密密码
 */
async function encryptPassword(password) {
  try {
    // 获取公钥
    const { data } = await getPublicKey()
    const { uuid, publicKey, enabled } = data

    // 如果未启用 RSA 加密，直接返回明文
    const isEnabled = enabled === true || enabled === 'true'
    if (!isEnabled) {
      return {
        encryptedPassword: password,
        encrypted: false,
        rsaUuid: null
      }
    }

    // 使用公钥加密密码
    const encryptor = new JSEncrypt()
    encryptor.setPublicKey(publicKey)
    const encryptedPassword = encryptor.encrypt(password)

    if (!encryptedPassword) {
      throw new Error('密码加密失败')
    }

    return {
      encryptedPassword,
      encrypted: true,
      rsaUuid: uuid
    }
  } catch (error) {
    console.error('RSA 加密失败:', error)
    // 加密失败时，根据配置决定是否允许明文登录
    proxy.$modal.msgError('密码加密失败，请刷新页面重试')
    throw error
  }
}

function handleLogin() {
  proxy.$refs.loginRef.validate(async valid => {
    if (valid) {
      loading.value = true

      try {
        // 加密密码
        const { encryptedPassword, encrypted, rsaUuid } = await encryptPassword(
          loginForm.value.password
        )

        // 构建登录表单数据
        const loginData = {
          username: loginForm.value.username,
          password: encryptedPassword,  // 加密后的密码
          code: loginForm.value.code,
          uuid: loginForm.value.uuid,
          encrypted,                     // 是否加密标识
          rsaUuid,                       // RSA 密钥 uuid
          rememberMe: loginForm.value.rememberMe
        }

        // 勾选了需要记住密码设置在 cookie 中设置记住用户名和密码
        if (loginForm.value.rememberMe) {
          Cookies.set("username", loginForm.value.username, { expires: 30 })
          Cookies.set("password", encrypt(loginForm.value.password), { expires: 30 })
          Cookies.set("rememberMe", loginForm.value.rememberMe, { expires: 30 })
        } else {
          // 否则移除
          Cookies.remove("username")
          Cookies.remove("password")
          Cookies.remove("rememberMe")
        }

        // 调用action的登录方法
        await userStore.login(loginData)

        const query = route.query
        const otherQueryParams = Object.keys(query).reduce((acc, cur) => {
          if (cur !== "redirect") {
            acc[cur] = query[cur]
          }
          return acc
        }, {})
        router.push({ path: redirect.value || "/", query: otherQueryParams })
      } catch (error) {
        console.error('登录失败:', error)
        // 重新获取验证码
        if (captchaEnabled.value) {
          getCode()
        }
      } finally {
        loading.value = false
      }
    }
  })
}

function getCode() {
  getCodeImg().then(res => {
    captchaEnabled.value = res.captchaEnabled === undefined ? true : res.captchaEnabled
    if (captchaEnabled.value) {
      codeUrl.value = "data:image/gif;base64," + res.img
      loginForm.value.uuid = res.uuid
    }
  })
}

function getCookie() {
  const username = Cookies.get("username")
  const password = Cookies.get("password")
  const rememberMe = Cookies.get("rememberMe")
  loginForm.value = {
    username: username === undefined ? loginForm.value.username : username,
    password: password === undefined ? loginForm.value.password : decrypt(password),
    rememberMe: rememberMe === undefined ? false : Boolean(rememberMe)
  }
}

async function handleWechatLogin() {
  if (wechatLoading.value) {
    return
  }
  wechatLoading.value = true
  try {
    if (redirect.value) {
      sessionStorage.setItem('multi_auth_redirect', redirect.value)
    } else {
      sessionStorage.removeItem('multi_auth_redirect')
    }
    const redirectUri = `${window.location.origin}/auth/callback/wechat-mp`
    const res = await getOAuthAuthorizeUrl('wechat-mp', redirectUri)
    const authorizeUrl = res && res.data && res.data.authorizeUrl
    if (!authorizeUrl) {
      ElMessage.error('未获取到微信授权跳转地址')
      wechatLoading.value = false
      return
    }
    window.location.href = authorizeUrl
  } catch (error) {
    console.error('获取微信授权地址失败:', error)
    wechatLoading.value = false
  }
}

function startSmsCooldown() {
  if (smsTimer) {
    clearInterval(smsTimer)
  }
  smsCooldown.value = 60
  smsTimer = setInterval(() => {
    if (smsCooldown.value <= 1) {
      clearInterval(smsTimer)
      smsTimer = null
      smsCooldown.value = 0
    } else {
      smsCooldown.value -= 1
    }
  }, 1000)
}

function startEmailCooldown() {
  if (emailTimer) {
    clearInterval(emailTimer)
  }
  emailCooldown.value = 60
  emailTimer = setInterval(() => {
    if (emailCooldown.value <= 1) {
      clearInterval(emailTimer)
      emailTimer = null
      emailCooldown.value = 0
    } else {
      emailCooldown.value -= 1
    }
  }, 1000)
}

function completeChallengeLogin(res, emptyBindMessage) {
  const authResult = res.data || {}
  const token = res.token || authResult.token
  if (authResult.status === "AUTHENTICATED" && token) {
    userStore.setLoginToken(token)
    const query = route.query
    const otherQueryParams = Object.keys(query).reduce((acc, cur) => {
      if (cur !== "redirect") {
        acc[cur] = query[cur]
      }
      return acc
    }, {})
    router.push({ path: redirect.value || "/", query: otherQueryParams })
    return
  }
  if (authResult.status === "NEED_BIND_OR_PROFILE") {
    ElMessage.warning(emptyBindMessage)
  } else {
    ElMessage.error("未获取到有效登录凭证")
  }
}

async function handleSendSmsCode() {
  const smsFormRef = proxy.$refs.smsLoginRef
  if (!smsFormRef) {
    return
  }
  try {
    await smsFormRef.validateField("phone")
  } catch {
    return
  }
  smsSending.value = true
  try {
    await sendChallengeCode("sms", smsForm.value.phone.trim())
    ElMessage.success("短信验证码已发送")
    startSmsCooldown()
  } catch (error) {
    console.error("发送短信验证码失败:", error)
  } finally {
    smsSending.value = false
  }
}

async function handleSendEmailCode() {
  const emailFormRef = proxy.$refs.emailLoginRef
  if (!emailFormRef) {
    return
  }
  try {
    await emailFormRef.validateField("email")
  } catch {
    return
  }
  emailSending.value = true
  try {
    await sendChallengeCode("email", emailForm.value.email.trim())
    ElMessage.success("邮箱验证码已发送")
    startEmailCooldown()
  } catch (error) {
    console.error("发送邮箱验证码失败:", error)
  } finally {
    emailSending.value = false
  }
}

function handleSmsLogin() {
  const smsFormRef = proxy.$refs.smsLoginRef
  if (!smsFormRef) {
    return
  }
  smsFormRef.validate(async valid => {
    if (!valid) {
      return
    }
    smsLoading.value = true
    try {
      const res = await multiAuthLogin("sms", smsForm.value.phone.trim(), smsForm.value.code.trim())
      completeChallengeLogin(res, "当前手机号尚未绑定系统账号，请先绑定账号或开启自动注册后重试")
    } catch (error) {
      console.error("短信登录失败:", error)
    } finally {
      smsLoading.value = false
    }
  })
}

function handleEmailLogin() {
  const emailFormRef = proxy.$refs.emailLoginRef
  if (!emailFormRef) {
    return
  }
  emailFormRef.validate(async valid => {
    if (!valid) {
      return
    }
    emailLoading.value = true
    try {
      const res = await multiAuthLogin("email", emailForm.value.email.trim(), emailForm.value.code.trim())
      completeChallengeLogin(res, "当前邮箱尚未绑定系统账号，请先绑定账号或开启自动注册后重试")
    } catch (error) {
      console.error("邮箱登录失败:", error)
    } finally {
      emailLoading.value = false
    }
  })
}

onBeforeUnmount(() => {
  if (smsTimer) {
    clearInterval(smsTimer)
    smsTimer = null
  }
  if (emailTimer) {
    clearInterval(emailTimer)
    emailTimer = null
  }
})

getCode()
getCookie()
</script>

<style lang='scss' scoped>
.login {
  display: flex;
  justify-content: center;
  align-items: center;
  height: 100%;
  background-image: url("../assets/images/login-background.jpg");
  background-size: cover;
}
.title {
  margin: 0px auto 30px auto;
  text-align: center;
  color: #707070;
}

.login-form {
  border-radius: 6px;
  background: #ffffff;
  width: 400px;
  padding: 25px 25px 5px 25px;
  z-index: 1;
  .el-input {
    height: 40px;
    input {
      height: 40px;
    }
  }
  .input-icon {
    height: 39px;
    width: 14px;
    margin-left: 0px;
  }
}
.login-tip {
  font-size: 13px;
  text-align: center;
  color: #bfbfbf;
}
.login-code {
  width: 33%;
  height: 40px;
  float: right;
  img {
    cursor: pointer;
    vertical-align: middle;
  }
}
.el-login-footer {
  height: 40px;
  line-height: 40px;
  position: fixed;
  bottom: 0;
  width: 100%;
  text-align: center;
  color: #fff;
  font-family: Arial;
  font-size: 12px;
  letter-spacing: 1px;
}
.login-code-img {
  height: 40px;
  padding-left: 12px;
}
.login-tabs {
  margin-bottom: 4px;
}
.sms-code-row {
  display: flex;
  width: 100%;
  gap: 10px;
  .el-input {
    flex: 1;
  }
  .sms-send-btn {
    width: 120px;
    height: 40px;
    flex-shrink: 0;
  }
}
.wechat-login-box {
  margin-bottom: 18px;
}

html.dark .login {
  background-image: linear-gradient(rgba(0, 0, 0, 0.55), rgba(0, 0, 0, 0.55)), url("../assets/images/login-background.jpg");
  .login-form {
    background: var(--el-bg-color-overlay) !important;
    box-shadow: 0 12px 40px rgba(0, 0, 0, 0.5);
  }
}
</style>
