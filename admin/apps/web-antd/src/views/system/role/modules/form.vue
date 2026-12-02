<script lang="ts" setup>
import type { VbenFormSchema } from '#/adapter/form';
import type { SystemRoleApi } from '#/api';

import { computed, nextTick, ref } from 'vue';

import { useVbenModal } from '@vben/common-ui';

import { message } from 'ant-design-vue';

import { useVbenForm, z } from '#/adapter/form';
import { createRoleApi, updateRoleApi } from '#/api';

const emit = defineEmits<{ success: [] }>();

const isEdit = ref(false);
const currentRow = ref<null | SystemRoleApi.Role>(null);

function buildSchema(edit: boolean): VbenFormSchema[] {
  const builtIn = !!currentRow.value?.builtIn;
  const schema: VbenFormSchema[] = [
    {
      component: 'Input',
      componentProps: {
        disabled: edit,
        placeholder: '大写字母、数字或下划线，如 AUDITOR',
      },
      fieldName: 'code',
      label: '角色编码',
      rules: z
        .string()
        .min(1, { message: '请输入角色编码' })
        .max(32, { message: '角色编码最多 32 个字符' })
        .regex(/^[A-Z][A-Z0-9_]*$/, {
          message: '角色编码需以大写字母开头，仅包含大写字母、数字或下划线',
        }),
    },
    {
      component: 'Input',
      componentProps: {
        placeholder: '角色名称',
      },
      fieldName: 'name',
      label: '角色名称',
      rules: z
        .string()
        .max(64, { message: '角色名称最多 64 个字符' })
        .refine((v) => v.trim().length > 0, { message: '请输入角色名称' }),
    },
    {
      component: 'Textarea',
      componentProps: {
        placeholder: '角色描述，可留空',
        rows: 3,
      },
      fieldName: 'description',
      label: '描述',
      rules: z.string().max(255, { message: '描述最多 255 个字符' }).nullish(),
    },
  ];

  if (edit) {
    schema.push({
      component: 'RadioGroup',
      componentProps: {
        disabled: builtIn,
        optionType: 'button',
        options: [
          { label: '启用', value: 'ENABLED' },
          { label: '禁用', value: 'DISABLED' },
        ],
      },
      fieldName: 'status',
      label: '状态',
    });
  }

  return schema;
}

const [Form, formApi] = useVbenForm({
  layout: 'vertical',
  schema: buildSchema(false),
  showDefaultActions: false,
});

const [Modal, modalApi] = useVbenModal({
  async onConfirm() {
    const { valid } = await formApi.validate();
    if (!valid) {
      return;
    }
    const values = await formApi.getValues();
    modalApi.lock();
    try {
      if (isEdit.value && currentRow.value) {
        await updateRoleApi(currentRow.value.id, {
          description: values.description,
          name: values.name,
          status: values.status,
        });
        message.success('角色已更新');
      } else {
        await createRoleApi({
          code: values.code,
          description: values.description,
          name: values.name,
        });
        message.success('角色已创建');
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
    const data = modalApi.getData<SystemRoleApi.Role>();
    currentRow.value = data ?? null;
    isEdit.value = !!data?.id;

    await nextTick();
    formApi.setState({ schema: buildSchema(isEdit.value) });
    await nextTick();
    formApi.resetForm();
    await nextTick();

    if (data) {
      formApi.setValues({
        code: data.code,
        description: data.description ?? '',
        name: data.name,
        status: data.status,
      });
    }
  },
});

const title = computed(() => (isEdit.value ? '编辑角色' : '新增角色'));
</script>

<template>
  <Modal :title="title">
    <Form class="mx-4" />
  </Modal>
</template>
