import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router/index.js'
import './style.css'
import { onUnauthorized, onForbidden } from './api/http.js'
import { useAuthStore } from './stores/auth.js'
import { fetchProfile } from './api/authApi.js'
import { refreshProfileAfterForbidden } from './utils/forbiddenProfileRefresh.js'

const app = createApp(App)
app.use(createPinia())
onUnauthorized(token => useAuthStore().expire(token))
onForbidden(token => refreshProfileAfterForbidden(useAuthStore(), token, router, fetchProfile))
app.use(router)
app.mount('#app')
