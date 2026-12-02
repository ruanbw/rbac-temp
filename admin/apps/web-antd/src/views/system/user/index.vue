<script lang="ts" setup>
import type { VxeTableGridOptions } from '#/adapter/vxe-table';
import type { SystemUserApi } from '#/api';

import { Page, useVbenModal } from '@vben/common-ui';
import { Plus } from '@vben/icons';
import { useUserStore } from '@vben/stores';
import { formatDateTime } from '@vben/utils';

import { Button, message, Modal, Tag } from 'ant-design-vue';

import { useVbenVxeGrid } from '#/adapter/vxe-table';
import { deleteUserApi, getUserListApi } from '#/api';

import UserForm from './modules/form.vue';
import ResetPassword from './modules/reset-password.vue';

const userStore = useUserStore();

/** 后端会拦自删，但前端先禁用避免白操作 */
function isSelf(row: SystemUserApi.User) {
  return (
    userStore.userInfo?.userId !== undefined &&
    String(row.id) === String(userStore.userInfo.userId)
  );
}

const [UserFormModal, userFormModalApi] = useVbenModal({
  connectedComponent: UserForm,
  destroyOnClose: true,
});

const [ResetPasswordModal, resetPasswordModalApi] = useVbenModal({
  connectedComponent: ResetPassword,
  destroyOnClose: true,
});

const [Grid, gridApi] = useVbenVxeGrid({
  formOptions: {
    schema: [
      {
        component: 'Input',
        componentProps: {
          allowClear: true,
          placeholder: '用户名或昵称',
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
        field: 'username',
        minWidth: 130,
        title: '用户名',
      },
      {
        field: 'nickname',
        minWidth: 130,
        title: '昵称',
      },
      {
        field: 'roleCodes',
        minWidth: 160,
        slots: { default: 'roles' },
        title: '角色',
      },
      {
        field: 'status',
        slots: { default: 'status' },
        title: '状态',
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
        width: 240,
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
          const result = await getUserListApi({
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
  } as VxeTableGridOptions<SystemUserApi.User>,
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
  userFormModalApi.setData(null).open();
}

function onEdit(row: SystemUserApi.User) {
  userFormModalApi.setData(row).open();
}

function onResetPassword(row: SystemUserApi.User) {
  resetPasswordModalApi.setData(row).open();
}

async function onDelete(row: SystemUserApi.User) {
  const confirmed = await confirmAction(
    `确定删除用户「${row.username}」吗？该操作不可恢复。`,
    '删除用户',
  );
  if (!confirmed) {
    return;
  }
  try {
    await deleteUserApi(row.id);
    message.success('删除成功');
    onRefresh();
  } catch {
    // 错误提示已由请求拦截器统一处理
  }
}
</script>

<template>
  <Page auto-content-height>
    <UserFormModal @success="onRefresh" />
    <ResetPasswordModal @success="onRefresh" />
    <Grid table-title="用户列表">
      <template #toolbar-tools>
        <Button
          v-access:code="'system:user:create'"
          type="primary"
          @click="onCreate"
        >
          <Plus class="size-4" />
          新增用户
        </Button>
      </template>
      <template #roles="{ row }">
        <span v-if="!row.roleCodes?.length">-</span>
        <Tag v-for="code in row.roleCodes" :key="code">{{ code }}</Tag>
      </template>
      <template #status="{ row }">
        <Tag :color="row.status === 'ENABLED' ? 'success' : 'default'">
          {{ row.status === 'ENABLED' ? '启用' : '禁用' }}
        </Tag>
      </template>
      <template #operation="{ row }">
        <Button
          v-access:code="'system:user:update'"
          :disabled="!row.manageable"
          size="small"
          type="link"
          @click="onEdit(row)"
        >
          编辑
        </Button>
        <Button
          v-access:code="'system:user:reset-password'"
          :disabled="!row.manageable"
          size="small"
          type="link"
          @click="onResetPassword(row)"
        >
          重置密码
        </Button>
        <Button
          v-access:code="'system:user:delete'"
          :disabled="!row.manageable || isSelf(row)"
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
