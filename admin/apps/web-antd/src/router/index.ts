import {
  createRouter,
  createWebHashHistory,
  createWebHistory,
} from 'vue-router';

import { resetStaticRoutes } from '@vben/utils';

import { createRouterGuard } from './guard';
import { routes } from './routes';

/**
 *  @zh_CN 创建vue-router实例
 */
const router = createRouter({
  history:
    import.meta.env.VITE_ROUTER_HISTORY === 'hash'
      ? createWebHashHistory(import.meta.env.VITE_BASE)
      : createWebHistory(import.meta.env.VITE_BASE),
  // 应该添加到路由的初始路由列表。
  routes,
  scrollBehavior: (to, _from, savedPosition) => {
    if (savedPosition) {
      return savedPosition;
    }
    return to.hash ? { behavior: 'smooth', el: to.hash } : { left: 0, top: 0 };
  },
  // 是否应该禁止尾部斜杠。
  // strict: true,
});

/**
 * 重置路由：既要移除为当前用户生成的路由记录，也要清空 Root 路由的 children。
 *
 * `@vben/access` 的 generateAccessible 是向 Root 的 children 里 push，并重新 addRoute(root)，
 * 只调 resetStaticRoutes 时旧子路由仍挂在 Root 上，换用户登录会被一起复活。
 */
const resetRoutes = () => {
  resetStaticRoutes(router, routes);
  const root = router.getRoutes().find((item) => item.path === '/');
  if (root?.children) {
    root.children.length = 0;
  }
};

// 创建路由守卫
createRouterGuard(router);

export { resetRoutes, router };
