<script setup lang="ts">
// 当前脚手架档位 + 解锁进度（§4.6 / §9）。把「放手」做成正向激励。
const props = defineProps<{ level: string }>();
const map: Record<string, { label: string; desc: string }> = {
  L1: { label: 'L1 全扶', desc: '先体验好结构长什么样' },
  L2: { label: 'L2 半扶', desc: '开始自己写结论句' },
  L3: { label: 'L3 放手', desc: '接近脱离 App 的真实能力' },
};
</script>

<template>
  <view class="badge">
    <text class="lv">{{ map[level]?.label || level }}</text>
    <text class="desc">{{ map[level]?.desc }}</text>
  </view>
</template>

<style lang="scss" scoped>
.badge {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
  background: rgba(124, 92, 240, 0.16);
  border: 1rpx solid $mf-violet-deep;
  border-radius: 999rpx;
  padding: 6rpx 18rpx;
}
.lv {
  color: $mf-violet;
  font-size: 22rpx;
  font-weight: 600;
}
.desc {
  color: $mf-text-dim;
  font-size: 18rpx;
}
</style>
