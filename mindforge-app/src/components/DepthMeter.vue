<script setup lang="ts">
// 实时深度条 + 逐维 evidence/tip（§4.1 / §7.2）。
import { computed } from 'vue';
import { tierLabel } from '@/api';
const props = defineProps<{ total: number; tier: string; dims?: any[]; oneLine?: string }>();
// 后端深度分 tier 为枚举名（SURFACE/ONWAY/THROUGH），统一映射中文标签。
const label = computed(() => tierLabel(props.tier));
function tierColor(t: string) {
  const l = tierLabel(t);
  if (l === '穿透') return '#34d399';
  if (l === '在路上') return '#fbbf24';
  return '#9b93c4';
}
</script>

<template>
  <view class="depth">
    <view class="head">
      <text class="title">思维深度</text>
      <text class="score" :style="{ color: tierColor(tier) }">{{ total }} · {{ label }}</text>
    </view>
    <view class="bar">
      <view class="fill" :style="{ width: total + '%', background: tierColor(tier) }" />
    </view>
    <text v-if="oneLine" class="oneline">{{ oneLine }}</text>
    <view v-if="dims && dims.length" class="dims">
      <view v-for="d in dims" :key="d.key" class="dim">
        <text class="k">{{ d.key }}</text>
        <text class="s" :class="{ low: d.score < 4 }">{{ d.score }}/4</text>
        <text class="tip">{{ d.tip }}</text>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.depth {
  background: $mf-surface-2;
  border-radius: 16rpx;
  padding: 20rpx;
}
.head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}
.title {
  color: $mf-text-dim;
  font-size: 24rpx;
}
.score {
  font-size: 30rpx;
  font-weight: 600;
}
.bar {
  margin: 14rpx 0;
  height: 14rpx;
  border-radius: 8rpx;
  background: $mf-border;
  overflow: hidden;
}
.fill {
  height: 100%;
  transition: width 0.4s ease;
}
.oneline {
  font-size: 22rpx;
  color: $mf-text;
}
.dims {
  margin-top: 12rpx;
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}
.dim {
  display: flex;
  gap: 12rpx;
  align-items: center;
}
.dim .k {
  color: $mf-violet;
  font-size: 22rpx;
  width: 48rpx;
}
.dim .s {
  font-size: 22rpx;
  color: $mf-success;
}
.dim .s.low {
  color: $mf-warn;
}
.dim .tip {
  flex: 1;
  font-size: 20rpx;
  color: $mf-text-dim;
}
</style>
