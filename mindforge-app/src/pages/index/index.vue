<script setup lang="ts">
const pains = [
  { icon: '🤯', t: '想得不少，但说不清' },
  { icon: '📄', t: 'PPT 写得像流水账' },
  { icon: '🎯', t: '汇报被评价不聚焦' },
  { icon: '🔄', t: '逻辑散，不知从何说起' },
];
const modules = [
  { icon: '📊', t: '场景训练', d: '5 步把想法锻造成结构', c: '#a78bfa', url: '/pages/training/training' },
  { icon: '🎭', t: '角色视角', d: '换位思考，先猜后揭晓', c: '#60a5fa', url: '/pages/role-view/role-view' },
  { icon: '📑', t: 'PPT 输出', d: '标题=结论，一页一问题', c: '#34d399', url: '/pages/ppt/ppt' },
  { icon: '📈', t: '成长系统', d: '5 维雷达看进步', c: '#fbbf24', url: '/pages/growth/growth' },
  { icon: '📝', t: '基线测/复测', d: '定起始档位，看进步在哪一维', c: '#f472b6', url: '/pages/assessment/assessment' },
  { icon: '🗄️', t: '训练历史', d: '回看 · 穿透分析 · 迁移回填', c: '#22d3ee', url: '/pages/archive/archive' },
];
function go(url: string) {
  uni.switchTab({ url, fail: () => uni.navigateTo({ url }) });
}
</script>

<template>
  <view class="page">
    <!-- 英雄区 -->
    <view class="hero">
      <view class="hero-glow" />
      <view class="hero-row">
        <text class="hero-emoji">🔨</text>
        <text class="logo">思维锻造</text>
      </view>
      <text class="slogan">把混乱的想法，锻造成可表达的结构</text>
      <view class="tags">
        <text v-for="w in ['想清楚', '说明白', '想透', '看本质']" :key="w" class="tag">{{ w }}</text>
      </view>
    </view>

    <!-- 痛点 -->
    <view class="section-title"><text class="bar" />你是否常遇到</view>
    <view class="pains">
      <view v-for="p in pains" :key="p.t" class="pain">
        <text class="pi">{{ p.icon }}</text>
        <text class="pt">{{ p.t }}</text>
      </view>
    </view>

    <!-- 训练入口 -->
    <view class="section-title"><text class="bar" />开始训练</view>
    <view class="mods">
      <view
        v-for="m in modules"
        :key="m.t"
        class="mod"
        hover-class="mod-hover"
        :style="{ '--accent': m.c }"
        @click="go(m.url)"
      >
        <view class="mi-wrap"><text class="mi">{{ m.icon }}</text></view>
        <view class="mtext">
          <text class="mt">{{ m.t }}</text>
          <text class="md">{{ m.d }}</text>
        </view>
        <text class="arrow">›</text>
      </view>
    </view>

    <text class="foot">MindForge · 把每一次表达都打磨成结构</text>
  </view>
</template>

<style lang="scss" scoped>
.page {
  padding: 28rpx 28rpx 48rpx;
}

/* —— 英雄区 —— */
.hero {
  position: relative;
  overflow: hidden;
  margin-top: 8rpx;
  padding: 44rpx 36rpx 40rpx;
  border-radius: $mf-radius-lg;
  background: $mf-grad-hero;
  border: 1rpx solid rgba(167, 139, 250, 0.22);
  box-shadow: $mf-shadow-glow;
}
.hero-glow {
  position: absolute;
  top: -120rpx;
  right: -80rpx;
  width: 360rpx;
  height: 360rpx;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(167, 139, 250, 0.45), transparent 65%);
  pointer-events: none;
}
.hero-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
}
.hero-emoji {
  font-size: 56rpx;
  filter: drop-shadow(0 4rpx 12rpx rgba(124, 92, 240, 0.6));
}
.logo {
  font-size: 56rpx;
  font-weight: 800;
  letter-spacing: 2rpx;
  color: $mf-text;
}
.slogan {
  display: block;
  margin-top: 20rpx;
  font-size: 30rpx;
  font-weight: 500;
  color: $mf-violet-soft;
}
.tags {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 24rpx;
}
.tag {
  font-size: 20rpx;
  color: $mf-violet;
  padding: 6rpx 18rpx;
  border-radius: 999rpx;
  background: rgba(124, 92, 240, 0.16);
  border: 1rpx solid rgba(124, 92, 240, 0.3);
}

/* —— 分区标题 —— */
.section-title {
  display: flex;
  align-items: center;
  gap: 12rpx;
  margin: 40rpx 0 18rpx;
  font-size: 26rpx;
  font-weight: 600;
  color: $mf-text-dim;
}
.bar {
  width: 6rpx;
  height: 26rpx;
  border-radius: 4rpx;
  background: $mf-grad-violet;
}

/* —— 痛点网格（响应式：移动 2 列，桌面自适应多列） —— */
.pains {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16rpx;
}
.pain {
  box-sizing: border-box;
  background: $mf-grad-surface;
  border: 1rpx solid $mf-border-soft;
  border-radius: $mf-radius;
  padding: 22rpx 20rpx;
  display: flex;
  align-items: center;
  gap: 14rpx;
}
.pi {
  font-size: 38rpx;
  line-height: 1;
}
.pt {
  flex: 1;
  font-size: 23rpx;
  color: $mf-text;
}

/* —— 训练模块（响应式：移动单列，桌面自适应多列填满宽度） —— */
.mods {
  display: grid;
  grid-template-columns: 1fr;
  gap: 16rpx;
}
.mod {
  position: relative;
  background: $mf-grad-surface;
  border: 1rpx solid $mf-border;
  border-radius: $mf-radius;
  padding: 26rpx 24rpx;
  display: flex;
  align-items: center;
  gap: 22rpx;
  overflow: hidden;
  transition: transform 0.15s ease, border-color 0.15s ease, box-shadow 0.15s ease;
}
/* 左侧色条 */
.mod::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 6rpx;
  background: var(--accent);
  opacity: 0.85;
}
.mod-hover {
  transform: translateY(-2rpx);
  border-color: var(--accent);
  box-shadow: 0 10rpx 30rpx rgba(0, 0, 0, 0.4);
}
.mi-wrap {
  flex-shrink: 0;
  width: 80rpx;
  height: 80rpx;
  border-radius: 18rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: color-mix(in srgb, var(--accent) 16%, transparent);
  border: 1rpx solid color-mix(in srgb, var(--accent) 30%, transparent);
}
.mi {
  font-size: 44rpx;
  line-height: 1;
}
.mtext {
  flex: 1;
  min-width: 0;
}
.mt {
  font-size: 30rpx;
  font-weight: 700;
  color: $mf-text;
}
.md {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
  color: $mf-text-dim;
}
.arrow {
  flex-shrink: 0;
  font-size: 44rpx;
  font-weight: 300;
  color: $mf-text-faint;
}

/* —— 页脚 —— */
.foot {
  display: block;
  margin-top: 44rpx;
  text-align: center;
  font-size: 20rpx;
  color: $mf-text-faint;
}

/* —— 桌面端：卡片填满更宽的容器（多列网格） —— */
/* #ifdef H5 */
@media (min-width: 700px) {
  .page {
    padding: 28rpx 40rpx 64rpx;
  }
  .pains {
    grid-template-columns: repeat(4, 1fr);
  }
  .mods {
    grid-template-columns: repeat(3, 1fr);
  }
}
@media (min-width: 700px) and (max-width: 920px) {
  .mods {
    grid-template-columns: repeat(2, 1fr);
  }
}
/* #endif */
</style>
