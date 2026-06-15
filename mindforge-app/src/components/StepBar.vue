<script setup lang="ts">
// 5 步进度条（PRD §6 / §3.1）。
const props = defineProps<{ current: string | null }>();
const steps = [
  { key: 'SCENARIO', label: '① 选择场景' },
  { key: 'DUMP', label: '② 倒出想法' },
  { key: 'PROBING', label: '③ 引导拆解' },
  { key: 'STRUCTURE', label: '④ 结构化' },
  { key: 'REVERSE', label: '⑤ 反向训练' },
];
const order = ['SCENARIO', 'DUMP', 'PROBING', 'STRUCTURE', 'REVERSE'];
function state(key: string): 'done' | 'active' | 'todo' {
  if (!props.current) return key === 'SCENARIO' ? 'active' : 'todo';
  const ci = order.indexOf(props.current);
  const ki = order.indexOf(key);
  if (ki < ci) return 'done';
  if (ki === ci) return 'active';
  return 'todo';
}
</script>

<template>
  <view class="stepbar">
    <view v-for="s in steps" :key="s.key" class="step" :class="state(s.key)">
      <view class="dot" />
      <text class="label">{{ s.label }}</text>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.stepbar {
  display: flex;
  justify-content: space-between;
  padding: 16rpx 8rpx;
}
.step {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8rpx;
}
.dot {
  width: 22rpx;
  height: 22rpx;
  border-radius: 50%;
  background: $mf-border;
}
.label {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.step.active .dot {
  background: $mf-violet;
  box-shadow: 0 0 0 6rpx rgba(167, 139, 250, 0.25);
}
.step.active .label {
  color: $mf-violet;
}
.step.done .dot {
  background: $mf-success;
}
</style>
