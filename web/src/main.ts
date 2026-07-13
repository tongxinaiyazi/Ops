import { createApp } from 'vue'
import { createPinia } from 'pinia'

import App from './App.vue'
import { installRouterGuards, router } from './router'
import { useUiStore } from './stores/ui'
import './styles/tokens.css'
import './styles/main.css'
import './styles/element.css'

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)

useUiStore(pinia).initialize()
installRouterGuards(router, pinia)

app.mount('#app')
