import { createApp } from 'vue'
import App from './App.vue'
import './styles/main.css'
import { boot } from './services/boot.js'

/**
 * 先确定数据源（探测同源后端）再挂载。
 * 探测是本地请求，失败也在几十毫秒内返回，不会让页面卡住。
 */
boot()
  .catch((error) => console.error(error))
  .finally(() => {
    document.getElementById('boot')?.remove()
    createApp(App).mount('#app')
  })
