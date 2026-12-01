import type { RouteRecordStringComponent } from '@vben/types';

import { requestClient } from '#/api/request';

/**
 * 获取当前登录用户的菜单路由
 */
export async function getAllMenusApi() {
  return requestClient.get<RouteRecordStringComponent[]>('/auth/routes');
}
