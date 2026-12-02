import type { Recordable, UserInfo } from '@vben/types';

import { ref } from 'vue';
import { useRouter } from 'vue-router';

import { LOGIN_PATH } from '@vben/constants';
import { preferences } from '@vben/preferences';
import { resetAllStores, useAccessStore, useUserStore } from '@vben/stores';

import { notification } from 'ant-design-vue';
import { defineStore } from 'pinia';

import { getAccessCodesApi, getUserInfoApi, loginApi, logoutApi } from '#/api';
import { $t } from '#/locales';
import { resetRoutes } from '#/router';
import { generateAccess } from '#/router/access';
import { accessRoutes } from '#/router/routes';

export const useAuthStore = defineStore('auth', () => {
  const accessStore = useAccessStore();
  const userStore = useUserStore();
  const router = useRouter();

  const loginLoading = ref(false);

  /**
   * 异步处理登录操作
   * Asynchronously handle the login process
   * @param params 登录表单数据
   */
  async function authLogin(
    params: Recordable<any>,
    onSuccess?: () => Promise<void> | void,
  ) {
    // 异步处理用户登录操作并获取 accessToken
    let userInfo: null | UserInfo = null;
    try {
      loginLoading.value = true;
      const { accessToken } = await loginApi(params);

      // 如果成功获取到 accessToken
      if (accessToken) {
        accessStore.setAccessToken(accessToken);

        const previousUserId = userStore.userInfo?.userId;

        // 获取用户信息并存储到 accessStore 中（fetchUserInfo 同时刷新权限码）
        userInfo = await fetchUserInfo();

        if (accessStore.loginExpired) {
          // 会话过期后的重新登录不经过路由守卫（isAccessChecked 已为 true），
          // 必须在这里重建上一个用户残留的动态路由与菜单。
          resetRoutes();
          accessStore.setIsAccessChecked(false);

          const { accessibleMenus, accessibleRoutes } = await generateAccess({
            roles: userInfo.roles ?? [],
            router,
            routes: accessRoutes,
          });
          accessStore.setAccessMenus(accessibleMenus);
          accessStore.setAccessRoutes(accessibleRoutes);
          accessStore.setIsAccessChecked(true);
          accessStore.setLoginExpired(false);

          // 换了人就一定回到首页；同一用户如果当前页面已不可访问（404），也回首页。
          const switchedUser =
            previousUserId !== undefined &&
            String(previousUserId) !== String(userInfo.userId);
          const resolved = router.resolve(router.currentRoute.value.fullPath);
          if (switchedUser || resolved.name === 'FallbackNotFound') {
            await router.replace(
              userInfo.homePath || preferences.app.defaultHomePath,
            );
          }
        } else {
          onSuccess
            ? await onSuccess?.()
            : await router.push(
                userInfo.homePath || preferences.app.defaultHomePath,
              );
        }

        if (userInfo?.realName) {
          notification.success({
            description: `${$t('authentication.loginSuccessDesc')}:${userInfo?.realName}`,
            duration: 3,
            message: $t('authentication.loginSuccess'),
          });
        }
      }
    } finally {
      loginLoading.value = false;
    }

    return {
      userInfo,
    };
  }

  async function logout(redirect: boolean = true) {
    // 没有令牌时（例如登录失败触发的登出）不必再请求一个注定 401 的接口
    if (accessStore.accessToken) {
      try {
        await logoutApi();
      } catch {
        // 不做任何处理
      }
    }
    resetAllStores();
    resetRoutes();
    accessStore.setLoginExpired(false);

    // 回登录页带上当前路由地址；已经在登录页时不要回填 redirect，
    // 否则会得到 /auth/login?redirect=%2Fauth%2Flogin
    const currentPath = router.currentRoute.value.path;
    await router.replace({
      path: LOGIN_PATH,
      query:
        redirect && currentPath !== LOGIN_PATH
          ? {
              redirect: encodeURIComponent(
                router.currentRoute.value.fullPath,
              ),
            }
          : {},
    });
  }

  /**
   * 拉取当前用户信息，并同步刷新权限码。
   *
   * 权限码在 store 里持久化，刷新页面时不会自动更新；只拉用户信息会让被撤销的按钮在
   * 重新登录前一直可见。两者在同一个请求里更新，界面不会出现「有菜单无按钮」的中间态。
   */
  async function fetchUserInfo() {
    const [userInfo, accessCodes] = await Promise.all([
      getUserInfoApi(),
      getAccessCodesApi(),
    ]);
    userStore.setUserInfo(userInfo);
    accessStore.setAccessCodes(accessCodes);
    return userInfo;
  }

  function $reset() {
    loginLoading.value = false;
  }

  return {
    $reset,
    authLogin,
    fetchUserInfo,
    loginLoading,
    logout,
  };
});
