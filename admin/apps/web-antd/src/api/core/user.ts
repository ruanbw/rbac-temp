import type { UserInfo } from '@vben/types';

import { requestClient } from '#/api/request';

/**
 * 获取当前登录用户信息
 */
export async function getUserInfoApi() {
  const userInfo = await requestClient.get<UserInfo>('/auth/me');
  // 后端 avatar 可能为 null，这里归一化为空串，避免头像组件拿到 null
  return { ...userInfo, avatar: userInfo.avatar ?? '' };
}
