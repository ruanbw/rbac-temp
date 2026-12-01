<script lang="ts" setup>
import type { TableProps } from 'ant-design-vue';

import type { SystemPermissionApi } from '#/api';

import { onMounted, ref } from 'vue';

import { Page, useVbenModal } from '@vben/common-ui';
import { Plus } from '@vben/icons';

import { Button, Card, message, Modal, Table, Tag } from 'ant-design-vue';

import { deletePermissionApi, getPermissionTreeApi } from '#/api';

import PermissionForm from './modules/form.vue';

type Permission = SystemPermissionApi.Permission;

/** antd Table 的插槽参数只提供 Record<string, any>，这里统一收敛为具体类型 */
function rowOf(record: unknown): Permission {
  return record as Permission;
}

const [PermissionFormModal, permissionFormModalApi] = useVbenModal({
  connectedComponent: PermissionForm,
  destroyOnClose: true,
});

const loading = ref(false);
const treeData = ref<Permission[]>([]);
const expandedRowKeys = ref<number[]>([]);

const columns: NonNullable<TableProps['columns']> = [
  { dataIndex: 'title', key: 'title', title: '标题', width: 220 },
  { dataIndex: 'type', key: 'type', title: '类型', width: 90 },
  { dataIndex: 'code', key: 'code', title: '权限码', width: 200 },
  { dataIndex: 'path', key: 'path', title: '路径', width: 170 },
  { dataIndex: 'component', key: 'component', title: '组件', width: 200 },
  { dataIndex: 'sort', key: 'sort', title: '排序', width: 80 },
  { dataIndex: 'status', key: 'status', title: '状态', width: 90 },
  { dataIndex: 'builtIn', key: 'builtIn', title: '内置', width: 80 },
  {
    fixed: 'right',
    key: 'operation',
    title: '操作',
    width: 220,
  },
];

function normalize(nodes: Permission[]): Permission[] {
  return nodes.map((node) => ({
    ...node,
    children: node.children?.length ? normalize(node.children) : undefined,
  }));
}

function collectIds(nodes: Permission[]): number[] {
  const ids: number[] = [];
  for (const node of nodes) {
    ids.push(node.id);
    if (node.children?.length) {
      ids.push(...collectIds(node.children));
    }
  }
  return ids;
}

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

async function loadData() {
  loading.value = true;
  try {
    const tree = await getPermissionTreeApi();
    treeData.value = normalize(tree);
    expandedRowKeys.value = collectIds(treeData.value);
  } catch {
    // 错误提示已由请求拦截器统一处理
  } finally {
    loading.value = false;
  }
}

function onExpand(expanded: boolean, record: Permission) {
  expandedRowKeys.value = expanded
    ? [...new Set([...expandedRowKeys.value, record.id])]
    : expandedRowKeys.value.filter((id) => id !== record.id);
}

function expandAll() {
  expandedRowKeys.value = collectIds(treeData.value);
}

function collapseAll() {
  expandedRowKeys.value = [];
}

function onCreateRoot() {
  permissionFormModalApi
    .setData({ defaultType: 'CATALOG', parentId: null, tree: treeData.value })
    .open();
}

function onCreateChild(row: Permission) {
  permissionFormModalApi
    .setData({
      defaultType: row.type === 'CATALOG' ? 'MENU' : 'BUTTON',
      parentId: row.id,
      tree: treeData.value,
    })
    .open();
}

function onEdit(row: Permission) {
  permissionFormModalApi.setData({ row, tree: treeData.value }).open();
}

async function onDelete(row: Permission) {
  const confirmed = await confirmAction(
    `确定删除「${row.title}」吗？存在子节点时无法删除；删除后该节点在所有角色上的授权会一并移除。`,
    '删除权限',
  );
  if (!confirmed) {
    return;
  }
  try {
    await deletePermissionApi(row.id);
    message.success('删除成功');
    await loadData();
  } catch {
    // 错误提示已由请求拦截器统一处理
  }
}

onMounted(loadData);
</script>

<template>
  <Page auto-content-height>
    <PermissionFormModal @success="loadData" />
    <Card :bordered="false">
      <div class="mb-4 flex items-center justify-between">
        <span class="text-base font-medium">权限列表</span>
        <div class="flex items-center gap-2">
          <Button @click="expandAll">展开全部</Button>
          <Button @click="collapseAll">收起全部</Button>
          <Button :loading="loading" @click="loadData">刷新</Button>
          <Button
            v-access:code="'system:permission:create'"
            type="primary"
            @click="onCreateRoot"
          >
            <Plus class="size-4" />
            新增根节点
          </Button>
        </div>
      </div>
      <Table
        :columns="columns"
        :data-source="treeData"
        :expanded-row-keys="expandedRowKeys"
        :loading="loading"
        :pagination="false"
        :scroll="{ x: 1320 }"
        row-key="id"
        size="middle"
        @expand="onExpand"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'type'">
            <Tag
              :color="
                record.type === 'CATALOG'
                  ? 'blue'
                  : record.type === 'MENU'
                    ? 'green'
                    : 'default'
              "
            >
              {{
                record.type === 'CATALOG'
                  ? '目录'
                  : record.type === 'MENU'
                    ? '菜单'
                    : '按钮'
              }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'code'">
            <span v-if="record.code" class="font-mono text-xs">
              {{ record.code }}
            </span>
            <span v-else class="text-gray-400">-</span>
          </template>
          <template v-else-if="column.key === 'path'">
            {{ record.path || '-' }}
          </template>
          <template v-else-if="column.key === 'component'">
            {{ record.component || '-' }}
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="record.status === 'ENABLED' ? 'success' : 'default'">
              {{ record.status === 'ENABLED' ? '启用' : '禁用' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'builtIn'">
            <Tag v-if="record.builtIn" color="blue">内置</Tag>
            <span v-else class="text-gray-400">-</span>
          </template>
          <template v-else-if="column.key === 'operation'">
            <Button
              v-access:code="'system:permission:create'"
              :disabled="record.type === 'BUTTON'"
              size="small"
              type="link"
              @click="onCreateChild(rowOf(record))"
            >
              新增子节点
            </Button>
            <Button
              v-access:code="'system:permission:update'"
              size="small"
              type="link"
              @click="onEdit(rowOf(record))"
            >
              编辑
            </Button>
            <Button
              v-access:code="'system:permission:delete'"
              :disabled="record.builtIn || (record.children?.length ?? 0) > 0"
              danger
              size="small"
              type="link"
              @click="onDelete(rowOf(record))"
            >
              删除
            </Button>
          </template>
        </template>
      </Table>
    </Card>
  </Page>
</template>
