<script setup lang="ts">
// 应用根组件。全局主题在 uni.scss / App style 中定义（深色 + 紫罗兰）。
</script>

<template>
  <view class="app-root"></view>
</template>

<style>
/* 全局深色背景，紫罗兰强调（对齐 PRD §6 设计要求）。
   响应式：移动端满铺单列；桌面端（≥700px）内容区限宽居中，
   顶/底栏保持全宽。卡片集合在各页内用 grid 自适应多列。
   注意：不使用 backdrop-filter（毛玻璃会拖垮 Edge/Chromium 合成线程→
   页面卡死、标签关不掉），改用不透明渐变底。 */

page {
  background-color: #100c20;
  color: #ece9f8;
  font-family: -apple-system, 'PingFang SC', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  -webkit-font-smoothing: antialiased;
  line-height: 1.5;
}

/* #ifdef H5 */
/* 桌面端可见的留白区域：单层轻渐变（避免多层大面积重绘）。 */
html,
body,
uni-app {
  background:
    radial-gradient(1100px 640px at 50% -12%, rgba(124, 92, 240, 0.15), transparent 62%),
    #09060f;
}

/* 顶部导航栏（.uni-page-head 是固定定位的实际栏体） */
uni-page-head .uni-page-head {
  background: linear-gradient(180deg, #221a40, #181230) !important;
  border-bottom: 1px solid rgba(124, 92, 240, 0.18);
}
uni-page-head .uni-page-head__title {
  font-weight: 700;
  letter-spacing: 0.5px;
}

/* 底部 TabBar：上缘高光 */
uni-tabbar .uni-tabbar {
  background: linear-gradient(180deg, #1a1334, #120d28) !important;
  border-top: 1px solid rgba(124, 92, 240, 0.18) !important;
}

/* —— 桌面端：内容区限宽居中（顶/底栏仍全宽，是常见的 web 布局）。
   只动内容列 uni-page，不碰 position:fixed 的导航/TabBar，杜绝菜单再被挤飞。 —— */
@media (min-width: 700px) {
  uni-app > uni-page {
    max-width: 1040px;
    min-height: 100vh;
    margin: 0 auto;
    background: linear-gradient(180deg, #0d091a, #0a0712);
    box-shadow: 0 0 0 1px rgba(124, 92, 240, 0.07);
  }
}

/* 滚动条 */
::-webkit-scrollbar {
  width: 8px;
  height: 8px;
}
::-webkit-scrollbar-thumb {
  background: rgba(124, 92, 240, 0.35);
  border-radius: 8px;
}
::-webkit-scrollbar-thumb:hover {
  background: rgba(124, 92, 240, 0.55);
}
::-webkit-scrollbar-track {
  background: transparent;
}

/* 文本选区 */
::selection {
  background: rgba(124, 92, 240, 0.4);
  color: #fff;
}
/* #endif */
</style>
