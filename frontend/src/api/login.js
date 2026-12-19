import request from '@/utils/request'

// 获取 RSA 公钥
export function getPublicKey() {
  return request({
    url: '/login/publicKey',
    method: 'get'
  })
}

// 登录方法
export function login(username, password, code, uuid, encrypted, rsaUuid) {
  const data = {
    username,
    password,
    code,
    uuid,
    encrypted,
    rsaUuid
  }
  return request({
    url: '/login',
    headers: {
      isToken: false,
      repeatSubmit: false
    },
    method: 'post',
    data: data
  })
}

// 注册方法
export function register(data) {
  return request({
    url: '/register',
    headers: {
      isToken: false
    },
    method: 'post',
    data: data
  })
}

// 获取用户详细信息
export function getInfo() {
  return request({
    url: '/getInfo',
    method: 'get'
  })
}

// 解锁屏幕
export function unlockScreen(password) {
  return request({
    url: '/unlockscreen',
    method: 'post',
    data: { password }
  })
}

// 退出方法
export function logout() {
  return request({
    url: '/logout',
    method: 'post'
  })
}

// 获取验证码
export function getCodeImg() {
  return request({
    url: '/captchaImage',
    headers: {
      isToken: false
    },
    method: 'get',
    timeout: 20000
  })
}

// 获取第三方 OAuth 授权跳转地址
export function getOAuthAuthorizeUrl(channel, redirectUri) {
  return request({
    url: '/auth/oauth/url',
    headers: {
      isToken: false
    },
    method: 'get',
    params: {
      channel,
      redirectUri
    }
  })
}

// 第三方 OAuth 回调换取登录态
export function oauthCallbackLogin(channel, code, state) {
  return request({
    url: `/auth/callback/${encodeURIComponent(channel)}`,
    headers: {
      isToken: false,
      repeatSubmit: false
    },
    method: 'get',
    params: {
      code,
      state
    }
  })
}

// 发送挑战验证码（sms / email）
export function sendChallengeCode(channel, target, scene = 'login', appKey = 'default') {
  return request({
    url: '/auth/challenge/send',
    headers: {
      isToken: false,
      repeatSubmit: false
    },
    method: 'post',
    data: {
      channel,
      target,
      scene,
      appKey
    }
  })
}

// 多渠道统一登录（sms / email / password 等）
export function multiAuthLogin(channel, principal, credential, extras = {}) {
  return request({
    url: '/auth/login',
    headers: {
      isToken: false,
      repeatSubmit: false,
      'X-Client-Type': 'pc'
    },
    method: 'post',
    data: {
      channel,
      principal,
      credential,
      extras
    }
  })
}