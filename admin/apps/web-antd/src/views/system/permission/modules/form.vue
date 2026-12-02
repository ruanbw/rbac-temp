<script lang="ts" setup>
import type { VbenFormSchema } from '#/adapter/form';
import type { SystemPermissionApi } from '#/api';

import { computed, nextTick, ref } from 'vue';

import { useVbenModal } from '@vben/common-ui';

import { message } from 'ant-design-vue';

import { useVbenForm, z } from '#/adapter/form';
import { createPermissionApi, updatePermissionApi } from '#/api';

interface FormData {
  defaultType?: SystemPermissionApi.PermissionType;
  parentId?: null | number;
  row?: SystemPermissionApi.Permission;
  tree?: SystemPermissionApi.Permission[];
}

interface PermissionFormValues {
  code?: null | string;
  component?: null | string;
  icon?: null | string;
  keepAlive?: boolean;
  name?: string;
  parentId?: null | number;
  path?: null | string;
  redirect?: null | string;
  sort?: number;
  status?: SystemPermissionApi.PermissionStatus;
  title?: string;
  type?: SystemPermissionApi.PermissionType;
  visible?: boolean;
}

interface ParentOption {
  children?: ParentOption[];
  id: number;
  selectable?: boolean;
  title: string;
  type: SystemPermissionApi.PermissionType;
}

const emit = defineEmits<{ success: [] }>();

const isEdit = ref(false);
const currentRow = ref<null | SystemPermissionApi.Permission>(null);
const parentOptions = ref<ParentOption[]>([]);

function buildParentOptions(
  nodes: SystemPermissionApi.Permission[],
  excludeId?: number,
): ParentOption[] {
  const result: ParentOption[] = [];
  for (const node of nodes) {
    // 排除自身及其子树，避免把节点挂到自己下面
    if (excludeId && node.id === excludeId) {
      continue;
    }
    // 只有目录和菜单可以作为父节点
    if (node.type === 'BUTTON') {
      continue;
    }
    const children = node.children?.length
      ? buildParentOptions(node.children, excludeId)
      : undefined;
    result.push({ children, id: node.id, title: node.title, type: node.type });
  }
  return result;
}

/**
 * 层级约束：MENU 的父节点必须是 CATALOG，BUTTON 的父节点必须是 MENU。
 *
 * 顶层节点全是 CATALOG，BUTTON 的候选父节点藏在其 MENU 子节点里，因此必须向下
 * 展开一层；直接按类型过滤顶层节点只会得到空列表。
 */
function filterParentOptions(
  nodes: ParentOption[],
  childType: SystemPermissionApi.PermissionType,
): ParentOption[] {
  if (childType === 'MENU') {
    return nodes
      .filter((node) => node.type === 'CATALOG')
      .map((node) => ({ ...node, children: undefined }));
  }
  if (childType === 'BUTTON') {
    return nodes
      .filter((node) => node.type === 'CATALOG')
      .map((node) => ({
        ...node,
        children: (node.children ?? [])
          .filter((child) => child.type === 'MENU')
          .map((child) => ({ ...child, children: undefined })),
        selectable: false,
      }))
      .filter((node) => (node.children?.length ?? 0) > 0);
  }
  return [];
}

/**
 * 查父节点在完整树中的类型：切换 type 后旧值可能仍指向不合法层级的节点，
 * 用它在提交前拦下，避免只靠后端 400。
 */
function parentTypeOf(id: number | string | undefined) {
  const target = Number(id);
  let found: SystemPermissionApi.PermissionType | undefined;
  const walk = (nodes: ParentOption[]) => {
    for (const node of nodes) {
      if (node.id === target) {
        found = node.type;
        return;
      }
      if (node.children?.length) {
        walk(node.children);
      }
    }
  };
  walk(parentOptions.value);
  return found;
}

function buildSchema(): VbenFormSchema[] {
  const builtIn = !!currentRow.value?.builtIn;
  // 有子节点的节点不允许改类型，否则会把子树挂到不合法的层级下
  const hasChildren = (currentRow.value?.children?.length ?? 0) > 0;

  return [
    {
      component: 'TreeSelect',
      componentProps: (values) => ({
        allowClear: true,
        disabled: builtIn,
        placeholder:
          values.type === 'MENU' ? '请选择上级目录' : '请选择上级菜单',
        treeData: filterParentOptions(
          parentOptions.value,
          (values.type as SystemPermissionApi.PermissionType | undefined) ??
            'MENU',
        ),
        fieldNames: { children: 'children', label: 'title', value: 'id' },
        treeDefaultExpandAll: true,
      }),
      dependencies: {
        if: (values) => values.type !== 'CATALOG',
        rules: (values) =>
          z
            .number({
              invalid_type_error: '请选择父节点',
              required_error: '请选择父节点',
            })
            .refine(
              (id) =>
                parentTypeOf(id) ===
                (values.type === 'MENU' ? 'CATALOG' : 'MENU'),
              { message: '父节点层级不正确，请重新选择' },
            ),
        triggerFields: ['type'],
      },
      fieldName: 'parentId',
      label: '父节点',
    },
    {
      component: 'RadioGroup',
      componentProps: {
        disabled: builtIn || hasChildren,
        optionType: 'button',
        options: [
          { label: '目录', value: 'CATALOG' },
          { label: '菜单', value: 'MENU' },
          { label: '按钮', value: 'BUTTON' },
        ],
      },
      defaultValue: 'MENU',
      fieldName: 'type',
      label: '类型',
      rules: 'required',
    },
    {
      component: 'Input',
      componentProps: {
        placeholder: '展示名称，如 用户管理',
      },
      fieldName: 'title',
      label: '标题',
      rules: z
        .string()
        .max(64, { message: '标题最多 64 个字符' })
        .refine((v) => v.trim().length > 0, { message: '请输入标题' }),
    },
    {
      component: 'Input',
      componentProps: {
        disabled: builtIn,
        placeholder: '路由名称，如 SystemUser',
      },
      fieldName: 'name',
      label: '名称',
      rules: z
        .string()
        .min(1, { message: '请输入名称' })
        .max(64, { message: '名称最多 64 个字符' })
        .regex(/^[A-Za-z][A-Za-z0-9_]*$/, {
          message: '名称需以字母开头，只能包含字母、数字和下划线',
        }),
    },
    {
      component: 'Input',
      componentProps: {
        disabled: builtIn,
        placeholder: '权限码，目录如 system:read，按钮如 system:user:create',
      },
      dependencies: {
        rules: (values) =>
          z
            .string()
            .min(1, {
              message:
                values.type === 'CATALOG'
                  ? '目录也必须填写权限码，如 system:read'
                  : '菜单与按钮必须填写权限码',
            })
            .max(64, { message: '权限码最多 64 个字符' })
            .regex(/^[a-z][a-z0-9:_-]*$/, {
              message:
                '权限码只能用小写字母、数字、冒号、下划线、连字符，且以字母开头',
            }),
        triggerFields: ['type'],
      },
      fieldName: 'code',
      label: '权限码',
    },
    {
      component: 'Input',
      componentProps: {
        disabled: builtIn,
        placeholder: '访问路径，如 /system/user',
      },
      dependencies: {
        if: (values) => values.type !== 'BUTTON',
        rules: (values) =>
          values.type === 'CATALOG' || values.type === 'MENU'
            ? z
                .string()
                .min(1, { message: '目录与菜单必须填写路径' })
                .max(128, { message: '路径最多 128 个字符' })
                .regex(/^\/[^\s]*$/, { message: '路径需以 / 开头且不能含空格' })
            : z.string().nullish(),
        triggerFields: ['type'],
      },
      fieldName: 'path',
      label: '路径',
    },
    {
      component: 'Input',
      componentProps: {
        disabled: builtIn,
        placeholder: '组件路径，如 /system/user/index',
      },
      dependencies: {
        if: (values) => values.type === 'MENU',
        rules: (values) =>
          values.type === 'MENU'
            ? z
                .string()
                .min(1, { message: '菜单必须填写组件路径' })
                .max(128, { message: '组件路径最多 128 个字符' })
                .regex(/^\/[^\s]*$/, {
                  message: '组件路径需以 / 开头且不能含空格',
                })
            : z.string().nullish(),
        triggerFields: ['type'],
      },
      fieldName: 'component',
      label: '组件',
    },
    {
      component: 'Input',
      componentProps: {
        placeholder: '重定向路径，可留空',
      },
      dependencies: {
        if: (values) => values.type !== 'BUTTON',
        triggerFields: ['type'],
      },
      fieldName: 'redirect',
      label: '重定向',
      rules: z
        .string()
        .max(128, { message: '重定向最多 128 个字符' })
        .nullish(),
    },
    {
      component: 'Input',
      componentProps: {
        placeholder: '图标名称，可留空',
      },
      dependencies: {
        if: (values) => values.type !== 'BUTTON',
        triggerFields: ['type'],
      },
      fieldName: 'icon',
      label: '图标',
      rules: z.string().max(64, { message: '图标最多 64 个字符' }).nullish(),
    },
    {
      component: 'InputNumber',
      componentProps: {
        class: 'w-full',
        max: 9999,
        min: 0,
        placeholder: '排序值，越小越靠前',
      },
      defaultValue: 0,
      fieldName: 'sort',
      label: '排序',
    },
    {
      component: 'RadioGroup',
      componentProps: {
        optionType: 'button',
        options: [
          { label: '启用', value: 'ENABLED' },
          { label: '禁用', value: 'DISABLED' },
        ],
      },
      defaultValue: 'ENABLED',
      fieldName: 'status',
      label: '状态',
    },
    {
      component: 'Switch',
      componentProps: {
        checkedChildren: '显示',
        unCheckedChildren: '隐藏',
      },
      defaultValue: true,
      dependencies: {
        if: (values) => values.type !== 'BUTTON',
        triggerFields: ['type'],
      },
      fieldName: 'visible',
      label: '是否显示',
    },
    {
      component: 'Switch',
      defaultValue: false,
      dependencies: {
        if: (values) => values.type === 'MENU',
        triggerFields: ['type'],
      },
      fieldName: 'keepAlive',
      label: '缓存页面',
    },
  ];
}

const [Form, formApi] = useVbenForm({
  layout: 'vertical',
  schema: buildSchema(),
  showDefaultActions: false,
});

const [Modal, modalApi] = useVbenModal({
  async onConfirm() {
    const { valid } = await formApi.validate();
    if (!valid) {
      return;
    }
    const values = await formApi.getValues<PermissionFormValues>();
    const type = values.type ?? 'MENU';
    const payload: SystemPermissionApi.SaveParams = {
      code: values.code ?? null,
      component: type === 'MENU' ? (values.component ?? null) : null,
      icon: type === 'BUTTON' ? null : (values.icon ?? null),
      keepAlive: type === 'MENU' ? !!values.keepAlive : false,
      name: values.name ?? '',
      parentId: type === 'CATALOG' ? null : (values.parentId ?? null),
      path: type === 'BUTTON' ? null : (values.path ?? null),
      redirect: type === 'BUTTON' ? null : (values.redirect ?? null),
      sort: values.sort ?? 0,
      status: values.status ?? 'ENABLED',
      title: values.title ?? '',
      type,
      visible: type === 'BUTTON' ? true : !!values.visible,
    };

    modalApi.lock();
    try {
      if (isEdit.value && currentRow.value) {
        await updatePermissionApi(currentRow.value.id, payload);
        message.success('权限已更新');
      } else {
        await createPermissionApi(payload);
        message.success('权限已创建');
      }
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
    const data = modalApi.getData<FormData>();
    currentRow.value = data?.row ?? null;
    isEdit.value = !!data?.row;
    parentOptions.value = buildParentOptions(data?.tree ?? [], data?.row?.id);

    await nextTick();
    formApi.setState({ schema: buildSchema() });
    await nextTick();
    formApi.resetForm();
    await nextTick();

    if (data?.row) {
      formApi.setValues({
        code: data.row.code,
        component: data.row.component,
        icon: data.row.icon,
        keepAlive: data.row.keepAlive,
        name: data.row.name,
        parentId: data.row.parentId,
        path: data.row.path,
        redirect: data.row.redirect,
        sort: data.row.sort,
        status: data.row.status,
        title: data.row.title,
        type: data.row.type,
        visible: data.row.visible,
      });
    } else {
      formApi.setValues({
        parentId: data?.parentId ?? null,
        sort: 0,
        status: 'ENABLED',
        type: data?.defaultType ?? 'MENU',
        visible: true,
      });
    }
  },
});

const title = computed(() => (isEdit.value ? '编辑权限' : '新增权限'));
</script>

<template>
  <Modal :title="title">
    <Form class="mx-4" />
  </Modal>
</template>
