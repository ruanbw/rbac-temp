<script lang="ts" setup>
import type { SystemPermissionApi, SystemRoleApi } from '#/api';

import { computed, ref } from 'vue';

import { useVbenModal } from '@vben/common-ui';

import { message, Spin, Tree } from 'ant-design-vue';

import {
  assignRolePermissionsApi,
  getPermissionTreeApi,
  getRoleApi,
} from '#/api';

interface TreeNode {
  children?: TreeNode[];
  code: null | string;
  key: number;
  title: string;
}

const emit = defineEmits<{ success: [] }>();

const currentRow = ref<null | SystemRoleApi.Role>(null);
const roleName = ref('');
const loading = ref(false);
const treeData = ref<TreeNode[]>([]);
const checkedKeys = ref<Array<number | string>>([]);
const expandedKeys = ref<Array<number | string>>([]);
const nodeMap = ref(new Map<number, TreeNode>());
/** 加载失败时树为空，此时保存会把角色权限清空，必须拦住 */
const loaded = ref(false);

const [Modal, modalApi] = useVbenModal({
  async onConfirm() {
    if (!currentRow.value) {
      return;
    }
    if (!loaded.value) {
      message.warning('权限数据尚未加载完成，请重试');
      return;
    }
    modalApi.lock();
    try {
      await assignRolePermissionsApi(currentRow.value.id, {
        codes: collectCodes(),
      });
      message.success('权限已保存');
      emit('success');
      modalApi.close();
    } catch {
      modalApi.unlock();
    }
  },
  async onOpenChange(isOpen) {
    if (!isOpen) {
      return;
    }
    currentRow.value = modalApi.getData<SystemRoleApi.Role>() ?? null;
    roleName.value = currentRow.value?.name ?? '';
    checkedKeys.value = [];
    loaded.value = false;
    if (!currentRow.value) {
      return;
    }
    await loadData(currentRow.value.id);
  },
});

/**
 * ant-design-vue 在 check-strictly 模式下会把 `update:checkedKeys` 的载荷改成
 * `{ checked, halfChecked }` 对象（回填时传数组仍然合法），因此两种形态都要接受，
 * 否则用户改动勾选后点保存会因 `.map` 抛错而被静默吞掉。
 */
function selectedKeys(): number[] {
  const value = checkedKeys.value as unknown;
  const list = Array.isArray(value)
    ? value
    : ((value as { checked?: Array<number | string> }).checked ?? []);
  return list.map(Number);
}

/**
 * 勾选节点 + 其所有祖先对应的权限码。
 * Tree 为 check-strictly 模式，勾选父节点不会自动勾选子节点，因此「只给页面、不给按钮」
 * 这种最小权限组合可以被表达；反过来，勾选按钮时要把页面和目录的 code 一起补上，
 * 否则菜单树里不会出现该页面。
 */
function collectCodes() {
  const selected = new Set(selectedKeys());
  const codes = new Set<string>();

  function visit(nodes: TreeNode[], ancestors: string[]) {
    for (const node of nodes) {
      const nextAncestors = node.code ? [...ancestors, node.code] : ancestors;
      if (selected.has(node.key)) {
        nextAncestors.forEach((code) => codes.add(code));
      }
      if (node.children?.length) {
        visit(node.children, nextAncestors);
      }
    }
  }

  visit(treeData.value, []);
  return [...codes];
}

async function loadData(roleId: number) {
  loading.value = true;
  try {
    const [permissions, detail] = await Promise.all([
      getPermissionTreeApi(),
      getRoleApi(roleId),
    ]);
    const map = new Map<number, TreeNode>();
    treeData.value = buildTree(permissions, map);
    nodeMap.value = map;
    roleName.value = detail.role?.name ?? currentRow.value?.name ?? '';
    expandedKeys.value = [...map.keys()];

    // 严格模式下勾选状态就是实际授予的节点：只勾页面不勾按钮，就是只读角色。
    const assigned = new Set(detail.permissionCodes);
    const nodes = [...map.values()].filter(
      (node) => typeof node.code === 'string',
    );
    // '*' 表示拥有全部权限（例如 ADMIN），这里展开为全部节点，
    // 避免用户直接保存时把通配权限覆盖成空集合
    checkedKeys.value = assigned.has('*')
      ? nodes.map((node) => node.key)
      : nodes
          .filter(
            (node) => typeof node.code === 'string' && assigned.has(node.code),
          )
          .map((node) => node.key);
    loaded.value = true;
  } catch {
    // 错误提示已由请求拦截器统一处理
  } finally {
    loading.value = false;
  }
}

function buildTree(
  nodes: SystemPermissionApi.Permission[],
  map: Map<number, TreeNode>,
): TreeNode[] {
  return nodes.map((node) => {
    const children = node.children?.length
      ? buildTree(node.children, map)
      : undefined;
    const treeNode: TreeNode = {
      children,
      code: node.code,
      key: node.id,
      title: node.code ? `${node.title} (${node.code})` : node.title,
    };
    map.set(node.id, treeNode);
    return treeNode;
  });
}

function onExpand(keys: Array<number | string>) {
  expandedKeys.value = keys;
}

const title = computed(() =>
  roleName.value ? `分配权限 - ${roleName.value}` : '分配权限',
);
</script>

<template>
  <Modal :title="title">
    <Spin :spinning="loading">
      <div class="max-h-[55vh] min-h-40 overflow-y-auto px-4">
        <Tree
          checkable
          check-strictly
          v-model:checked-keys="checkedKeys"
          :expanded-keys="expandedKeys"
          :selectable="false"
          :tree-data="treeData"
          @expand="onExpand"
        />
      </div>
    </Spin>
  </Modal>
</template>
