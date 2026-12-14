import { createApp } from 'vue'
import { ElButton, ElInput } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import 'element-plus/es/components/input/style/css'
import 'element-plus/es/components/message/style/css'
import App from './core/App.vue'
import router from './core/router'
import './core/style.css'

createApp(App).use(ElButton).use(ElInput).use(router).mount('#app')
