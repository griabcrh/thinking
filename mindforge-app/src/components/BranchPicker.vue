<script setup lang="ts">
// ③ 分支选择卡（§3.1 / §6）。默认高亮项随脚手架档位变化（仅推荐，不强制）。
const props = defineProps<{ scaffoldLevel: string }>();
const emit = defineEmits<{ (e: 'pick', branch: string): void }>();
// L1/L2 默认高亮固化，L3 默认高亮 AI。
const recommend = props.scaffoldLevel === 'L3' ? 'AI' : 'SCRIPT';
</script>

<template>
  <view class="picker">
    <text class="hint">进入「引导拆解」，二选一（可组合）：</text>
    <view class="cards">
      <view
        class="card"
        :class="{ rec: recommend === 'SCRIPT' }"
        hover-class="card-press"
        @click="emit('pick', 'SCRIPT')"
      >
        <text class="emoji">🧱</text>
        <text class="name">固化训练路径</text>
        <text class="desc">跟着步骤想，稳。新手/想快速上手</text>
        <text v-if="recommend === 'SCRIPT'" class="badge">推荐</text>
      </view>
      <view
        class="card"
        :class="{ rec: recommend === 'AI' }"
        hover-class="card-press"
        @click="emit('pick', 'AI')"
      >
        <text class="emoji">💬</text>
        <text class="name">AI 自由追问</text>
        <text class="desc">跟 AI 对话挖，深。已熟练/挖个性化盲点</text>
        <text v-if="recommend === 'AI'" class="badge">推荐</text>
      </view>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.picker {
  padding: 8rpx 0;
}
.hint {
  font-size: 24rpx;
  color: $mf-text-dim;
}
.cards {
  display: flex;
  gap: 20rpx;
  margin-top: 16rpx;
}
.card {
  position: relative;
  flex: 1;
  background: $mf-grad-surface;
  border: 2rpx solid $mf-border;
  border-radius: 16rpx;
  padding: 28rpx 24rpx;
  display: flex;
  flex-direction: column;
  gap: 10rpx;
  transition: transform 0.15s ease, border-color 0.15s ease;
}
.card.rec {
  border-color: $mf-violet;
  box-shadow: 0 0 0 4rpx rgba(167, 139, 250, 0.18);
}
.card-press {
  transform: translateY(-3rpx);
  border-color: $mf-violet;
}
.emoji {
  font-size: 44rpx;
}
.name {
  font-size: 28rpx;
  font-weight: 600;
  color: $mf-text;
}
.desc {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.badge {
  position: absolute;
  top: 16rpx;
  right: 16rpx;
  font-size: 18rpx;
  color: $mf-violet;
  border: 1rpx solid $mf-violet;
  border-radius: 8rpx;
  padding: 2rpx 8rpx;
}
</style>
