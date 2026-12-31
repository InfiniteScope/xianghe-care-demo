import { defineAsyncComponent, h, type Component } from 'vue'
import PageState from './components/PageState.vue'

// A failed dynamic import may be cached by the browser. An explicit reload also
// fetches a fresh asset manifest, retaining the requested hash and session.
export function lazyPage(loader: () => Promise<{default: Component}>) {
  return defineAsyncComponent({
    loader,
    delay: 240,
    loadingComponent: () => h(PageState,{state:'loading',title:'正在打开页面…'}),
    errorComponent: {
      inheritAttrs:false,
      render: () => h(PageState, {
        state:'error', title:'这个页面暂时没有加载成功',
        hint:'请检查网络连接，再重新打开当前页面。',
        action:'重新打开', onRetry: () => window.location.reload()
      })
    }
  })
}
