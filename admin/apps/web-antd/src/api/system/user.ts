import { requestClient } from '#/api/request';

export namespace SystemUserApi {
  export type UserStatus = 'DISABLED' | 'ENABLED';

  /** 用户 */
  export interface User {
    createdAt: string;
    id: number;
    /** 当前登录用户是否可管理该用户 */
    manageable: boolean;
    nickname: string;
    /** 角色编码数组 */
    roleCodes: string[];
    status: UserStatus;
    updatedAt: string;
    username: string;
  }

  /** 分页结果 */
  export interface PageResult<T> {
    page: number;
    pages: number;
    records: T[];
    size: number;
    total: number;
  }

  export interface ListParams {
    keyword?: string;
    page?: number;
    size?: number;
  }

  export interface CreateParams {
    nickname?: string;
    password: string;
    roleCodes?: string[];
    status?: UserStatus;
    username: string;
  }

  export interface UpdateParams {
    nickname?: string;
    roleCodes?: string[];
    status?: UserStatus;
  }

  export interface ResetPasswordParams {
    newPassword: string;
  }

  export interface Option {
    /** 次要文案，如用户名 */
    description?: string;
    disabled: boolean;
    label: string;
    /** 用户数字 id */
    value: number | string;
  }

  export interface OptionParams {
    ids?: string;
    keyword?: string;
    limit?: number;
  }
}

/**
 * 用户分页列表
 */
export async function getUserListApi(params: SystemUserApi.ListParams) {
  return requestClient.get<SystemUserApi.PageResult<SystemUserApi.User>>(
    '/users',
    { params },
  );
}

/**
 * 用户详情
 */
export async function getUserApi(id: number) {
  return requestClient.get<SystemUserApi.User>(`/users/${id}`);
}

/**
 * 创建用户
 */
export async function createUserApi(data: SystemUserApi.CreateParams) {
  return requestClient.post<SystemUserApi.User>('/users', data);
}

/**
 * 更新用户
 */
export async function updateUserApi(
  id: number,
  data: SystemUserApi.UpdateParams,
) {
  return requestClient.put<SystemUserApi.User>(`/users/${id}`, data);
}

/**
 * 删除用户
 */
export async function deleteUserApi(id: number) {
  return requestClient.delete<null>(`/users/${id}`);
}

/**
 * 批量删除用户
 */
export async function batchDeleteUsersApi(data: { ids: number[] }) {
  return requestClient.post<null>('/users/batch-delete', data);
}

/**
 * 重置用户密码
 */
export async function resetUserPasswordApi(
  id: number,
  data: SystemUserApi.ResetPasswordParams,
) {
  return requestClient.post<null>(`/users/${id}/reset-password`, data);
}

/**
 * 用户下拉选项
 */
export async function getUserOptionsApi(params?: SystemUserApi.OptionParams) {
  return requestClient.get<SystemUserApi.Option[]>('/users/options', {
    params,
  });
}
