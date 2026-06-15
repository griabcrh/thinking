<script setup lang="ts">
import { ref } from 'vue';
import * as api from '@/api';
import { TOKEN_KEY, USER_ID_KEY } from '@/api/config';

const account = ref('demo');

async function webLogin() {
  const r = await api.webLogin(account.value);
  uni.setStorageSync(TOKEN_KEY, r.token);
  uni.setStorageSync(USER_ID_KEY, r.userId);
  uni.showToast({ title: '已登录 ' + r.nickname, icon: 'success' });
  uni.switchTab({ url: '/pages/index/index' });
}

// #ifdef MP-WEIXIN
async function wxLogin() {
  uni.login({
    provider: 'weixin',
    success: async (res) => {
      const r = await api.wxLogin(res.code);
      uni.setStorageSync(TOKEN_KEY, r.token);
      uni.setStorageSync(USER_ID_KEY, r.userId);
      uni.switchTab({ url: '/pages/index/index' });
    },
  });
}
// #endif
</script>

<template>
  <view class="page">
    <view class="brand">
      <view class="emoji-badge"><text class="emoji">🔨</text></view>
      <text class="logo">思维锻造</text>
      <text class="sub">把混乱的想法，锻造成可表达的结构</text>
    </view>
    <view class="form">
      <input v-model="account" class="inp" placeholder="账号（H5 演示）" />
      <button class="btn" @click="webLogin">登录 / 注册</button>
      <!-- #ifdef MP-WEIXIN -->
      <button class="btn wx" @click="wxLogin">微信一键登录</button>
      <!-- #endif -->
    </view>
    <text class="foot">想清楚 · 说明白 · 想透 · 看本质</text>
  </view>
</template>

<style lang="scss" scoped>
.page {
  min-height: 88vh;
  padding: 96rpx 48rpx 64rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}
.brand {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-bottom: 64rpx;
}
.emoji-badge {
  width: 132rpx;
  height: 132rpx;
  border-radius: 32rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: $mf-grad-hero;
  border: 1rpx solid rgba(167, 139, 250, 0.3);
  box-shadow: $mf-shadow-glow;
}
.emoji {
  font-size: 64rpx;
  filter: drop-shadow(0 4rpx 12rpx rgba(124, 92, 240, 0.6));
}
.logo {
  font-size: 56rpx;
  font-weight: 800;
  letter-spacing: 2rpx;
  color: $mf-text;
  margin-top: 28rpx;
}
.sub {
  font-size: 24rpx;
  color: $mf-violet-soft;
  margin-top: 14rpx;
}
.form {
  width: 100%;
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}
.inp {
  width: 100%;
  background: $mf-surface-2;
  border: 1rpx solid $mf-border;
  border-radius: 14rpx;
  padding: 22rpx;
  font-size: 26rpx;
  color: $mf-text;
  box-sizing: border-box;
}
.btn {
  width: 100%;
  background: $mf-grad-violet;
  color: #fff;
  border-radius: 14rpx;
  font-size: 28rpx;
  font-weight: 600;
  box-shadow: 0 10rpx 26rpx rgba(124, 92, 240, 0.35);
}
.btn.wx {
  background: #07c160;
  box-shadow: 0 10rpx 26rpx rgba(7, 193, 96, 0.3);
}
.foot {
  margin-top: 56rpx;
  font-size: 20rpx;
  color: $mf-text-faint;
}
</style>
