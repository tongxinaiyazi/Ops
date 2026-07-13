import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

export type ColorMode = 'light' | 'dark'

function initialColorMode(): ColorMode {
  const stored = localStorage.getItem('agentops-color-mode')
  if (stored === 'light' || stored === 'dark') return stored
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

export const useUiStore = defineStore('ui', () => {
  const colorMode = ref<ColorMode>(initialColorMode())
  const mobileNavigationOpen = ref(false)
  const isDark = computed(() => colorMode.value === 'dark')

  function applyColorMode(mode: ColorMode): void {
    colorMode.value = mode
    document.documentElement.dataset.theme = mode
    localStorage.setItem('agentops-color-mode', mode)
  }

  function toggleColorMode(): void {
    applyColorMode(isDark.value ? 'light' : 'dark')
  }

  function initialize(): void {
    document.documentElement.dataset.theme = colorMode.value
  }

  return {
    colorMode,
    mobileNavigationOpen,
    isDark,
    applyColorMode,
    toggleColorMode,
    initialize,
  }
})
