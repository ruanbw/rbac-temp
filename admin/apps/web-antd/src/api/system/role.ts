import { requestClient } from '#/api/request';

export namespace SystemRoleApi {
  export type RoleStatus = 'DISABLED' | 'ENABLED';

  /** 角色 */
  export interface Role {
    builtIn: boolean;
    code: string;
    createdAt: string;
    description: null | string;
    id: number;
    /** 当前登录用户是否可管理该角色 */
    manageable?: boolean;
    name: string;
    /** 是否允许分配权限（内置角色为 false） */
    permissionsEditable?: boolean;
    status: RoleStatus;
    updatedAt: string;
  }

  /** 角色详情，额外返回已分配的权限编码与关联用户数 */
  export interface RoleDetail {
    permissionCodes: string[];
    role: Role;
    userCount: number;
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
    code: string;
    description?: string;
    name: string;
  }

  export interface UpdateParams {
    description?: string;
    name: string;
    status?: RoleStatus;
  }

  export interface AssignPermissionsParams {
    codes: string[];
  }

  export interface Option {
    /** 角色编码；用户表单提交 roleCodes 时用它，不要用数字 id */
    code?: null | string;
    /** 次要文案，如角色编码 */
    description?: string;
    disabled: boolean;
    label: string;
    /** 角色数字 id；用户的 roleCodes 要提交 code，不是这个值 */
    value: number | string;
  }

  export interface OptionParams {
    ids?: string;
    keyword?: string;
    limit?: number;
  }
}

/**
 * 角色分页列表
 */
export async function getRoleListApi(params: SystemRoleApi.ListParams) {
  return requestClient.get<SystemRoleApi.PageResult<SystemRoleApi.Role>>(
    '/roles',
    { params },
  );
}

/**
 * 角色详情（含 permissionCodes）
 */
export async function getRoleApi(id: number) {
  return requestClient.get<SystemRoleApi.RoleDetail>(`/roles/${id}`);
}

/**
 * 创建角色
 */
export async function createRoleApi(data: SystemRoleApi.CreateParams) {
  return requestClient.post<SystemRoleApi.Role>('/roles', data);
}

/**
 * 更新角色
 */
export async function updateRoleApi(
  id: number,
  data: SystemRoleApi.UpdateParams,
) {
  return requestClient.put<SystemRoleApi.Role>(`/roles/${id}`, data);
}

/**
 * 删除角色
 */
export async function deleteRoleApi(id: number) {
  return requestClient.delete<null>(`/roles/${id}`);
}

/**
 * 为角色分配权限
 */
export async function assignRolePermissionsApi(
  id: number,
  data: SystemRoleApi.AssignPermissionsParams,
) {
  return requestClient.put<SystemRoleApi.RoleDetail>(
    `/roles/${id}/permissions`,
    data,
  );
}

/**
 * 角色下拉选项
 */
export async function getRoleOptionsApi(params?: SystemRoleApi.OptionParams) {
  return requestClient.get<SystemRoleApi.Option[]>('/roles/options', {
    params,
  });
}
