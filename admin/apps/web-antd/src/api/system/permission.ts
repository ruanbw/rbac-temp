import { requestClient } from '#/api/request';

export namespace SystemPermissionApi {
  export type PermissionStatus = 'DISABLED' | 'ENABLED';
  export type PermissionType = 'BUTTON' | 'CATALOG' | 'MENU';

  /** 权限节点 */
  export interface Permission {
    builtIn: boolean;
    children?: Permission[];
    code: null | string;
    component: null | string;
    createdAt: string;
    icon: null | string;
    id: number;
    keepAlive: boolean;
    name: string;
    parentId: null | number;
    path: null | string;
    redirect: null | string;
    sort: number;
    status: PermissionStatus;
    title: string;
    type: PermissionType;
    updatedAt: string;
    visible: boolean;
  }

  /** 新增/编辑权限节点的请求体 */
  export interface SaveParams {
    code?: null | string;
    component?: null | string;
    icon?: null | string;
    keepAlive?: boolean;
    name: string;
    parentId?: null | number;
    path?: null | string;
    redirect?: null | string;
    sort?: number;
    status?: PermissionStatus;
    title: string;
    type: PermissionType;
    visible?: boolean;
  }
}

/**
 * 权限树（含按钮）
 */
export async function getPermissionTreeApi() {
  return requestClient.get<SystemPermissionApi.Permission[]>('/permissions');
}

/**
 * 权限节点详情（不含 children）
 */
export async function getPermissionApi(id: number) {
  return requestClient.get<SystemPermissionApi.Permission>(
    `/permissions/${id}`,
  );
}

/**
 * 新增权限节点
 */
export async function createPermissionApi(
  data: SystemPermissionApi.SaveParams,
) {
  return requestClient.post<SystemPermissionApi.Permission>(
    '/permissions',
    data,
  );
}

/**
 * 更新权限节点
 */
export async function updatePermissionApi(
  id: number,
  data: SystemPermissionApi.SaveParams,
) {
  return requestClient.put<SystemPermissionApi.Permission>(
    `/permissions/${id}`,
    data,
  );
}

/**
 * 删除权限节点
 */
export async function deletePermissionApi(id: number) {
  return requestClient.delete<null>(`/permissions/${id}`);
}
