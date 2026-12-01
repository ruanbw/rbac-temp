<script lang="ts" setup>
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type { SystemRoleApi } from '#/api';

import { Page, useVbenModal } from '@vben/common-ui';
import { Plus } from '@vben/icons';
import { formatDateTime } from '@vben/utils';

import { Button, message, Modal, Tag } from 'ant-design-vue';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { deleteRoleApi, getRoleListApi } from '#/api';

import AssignPermission from './modules/assign-permission.vue';
import RoleForm from './modules/form.vue';

const [RoleFormModal, roleFormModalApi] = useVbenModal({
  connectedComponent: RoleForm,
  destroyOnClose: true,
});

const [AssignPermissionModal, assignPermissionModalApi] = useVbenModal({
  connectedComponent: AssignPermission,
  destroyOnClose: true,
});

const [Grid, gridApi] = useVbenVxeGrid({
  formOptions: {
    schema: [
      {
        component: 'Input',
        componentProps: {
          allowClear: true,
          placeholder: '角色编码或名称',
        },
        fieldName: 'keyword',
        label: '关键字',
      },
    ],
    submitOnChange: true,
  },
  gridOptions: {
    columns: [
      {
        field: 'code',
        minWidth: 140,
        title: '角色编码',
      },
      {
        field: 'name',
        minWidth: 140,
        title: '角色名称',
      },
      {
        field: 'description',
        minWidth: 180,
        title: '描述',
      },
      {
        field: 'status',
        slots: { default: 'status' },
        title: '状态',
        width: 90,
      },
      {
        field: 'builtIn',
        slots: { default: 'builtIn' },
        title: '类型',
        width: 90,
      },
      {
        field: 'createdAt',
        formatter: ({ cellValue }: { cellValue?: null | string }) =>
          formatDateTime(cellValue ?? undefined) || '-',
        minWidth: 170,
        title: '创建时间',
      },
      {
        field: 'operation',
        fixed: 'right',
        slots: { default: 'operation' },
        title: '操作',
        width: 260,
      },
    ],
    height: 'auto',
    keepSource: true,
    pagerConfig: {
      pageSize: 20,
    },
    proxyConfig: {
      ajax: {
        query: async ({ page }, formValues) => {
          const result = await getRoleListApi({
            keyword: formValues?.keyword,
            page: page.currentPage,
            size: page.pageSize,
          });
          return { items: result.records, total: result.total };
        },
      },
    },
    rowConfig: {
      keyField: 'id',
    },
    toolbarConfig: {
      custom: true,
      export: false,
      refresh: true,
      search: true,
      zoom: true,
    },
  } as VxeTableGridOptions<SystemRoleApi.Role>,
});

function confirmAction(content: string, title: string) {
  return new Promise<boolean>((resolve) => {
    Modal.confirm({
      content,
      onCancel: () => resolve(false),
      onOk: () => resolve(true),
      okButtonProps: { danger: true },
      title,
    });
  });
}

function onRefresh() {
  gridApi.query();
}

function onCreate() {
  roleFormModalApi.setData(null).open();
}

function onEdit(row: SystemRoleApi.Role) {
  roleFormModalApi.setData(row).open();
}

function onAssign(row: SystemRoleApi.Role) {
  assignPermissionModalApi.setData(row).open();
}

async function onDelete(row: SystemRoleApi.Role) {
  const confirmed = await confirmAction(
    `确定删除角色「${row.name}」吗？仍有用户持有该角色时无法删除。`,
    '删除角色',
  );
  if (!confirmed) {
    return;
  }
  try {
    await deleteRoleApi(row.id);
    message.success('删除成功');
    onRefresh();
  } catch {
    // 错误提示已由请求拦截器统一处理
  }
}
</script>

<template>
  <Page auto-content-height>
    <RoleFormModal @success="onRefresh" />
    <AssignPermissionModal @success="onRefresh" />
    <Grid table-title="角色列表">
      <template #toolbar-tools>
        <Button
          v-access:code="'system:role:create'"
          type="primary"
          @click="onCreate"
        >
          <Plus class="size-4" />
          新增角色
        </Button>
      </template>
      <template #status="{ row }">
        <Tag :color="row.status === 'ENABLED' ? 'success' : 'default'">
          {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
        </Tag>
      </template>
      <template #builtIn="{ row }">
        <Tag :color="row.builtIn ? 'blue' : 'default'">
          {{ row.builtIn ? '内置' : '自定义' }}
        </Tag>
      </template>
      <template #operation="{ row }">
        <Button
          v-access:code="'system:role:update'"
          :disabled="row.manageable === false"
          size="small"
          type="link"
          @click="onEdit(row)"
        >
          编辑
        </Button>
        <Button
          v-access:code="'system:role:assign'"
          :disabled="row.permissionsEditable === false"
          size="small"
          type="link"
          @click="onAssign(row)"
        >
          分配权限
        </Button>
        <Button
          v-access:code="'system:role:delete'"
          :disabled="row.builtIn || row.manageable === false"
          danger
          size="small"
          type="link"
          @click="onDelete(row)"
        >
          删除
        </Button>
      </template>
    </Grid>
  </Page>
</template>
