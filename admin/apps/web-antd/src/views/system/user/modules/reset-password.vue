<script lang="ts" setup>
import type { SystemUserApi } from '#/api';

import { computed, ref } from 'vue';

import { useVbenModal } from '@vben/common-ui';

import { message } from 'ant-design-vue';

import { useVbenForm, z } from '#/adapter/form';
import { resetUserPasswordApi } from '#/api';

const emit = defineEmits<{ success: [] }>();

const currentRow = ref<null | SystemUserApi.User>(null);

const [Form, formApi] = useVbenForm({
  layout: 'vertical',
  schema: [
    {
      component: 'InputPassword',
      componentProps: {
        placeholder: '请输入新密码，8-64 位',
      },
      fieldName: 'newPassword',
      label: '新密码',
      rules: z
        .string()
        .min(8, { message: '密码至少 8 位' })
        .max(64, { message: '密码最多 64 位' })
        .refine((value) => new TextEncoder().encode(value).length <= 72, {
          message: '密码 UTF-8 编码后不能超过 72 字节',
        }),
    },
  ],
  showDefaultActions: false,
});

const [Modal, modalApi] = useVbenModal({
  async onConfirm() {
    const { valid } = await formApi.validate();
    if (!valid || !currentRow.value) {
      return;
    }
    const values = await formApi.getValues();
    modalApi.lock();
    try {
      await resetUserPasswordApi(currentRow.value.id, {
        newPassword: values.newPassword,
      });
      message.success('密码已重置');
      emit('success');
      modalApi.close();
    } catch {
      modalApi.unlock();
    }
  },
  onOpenChange(isOpen) {
    if (isOpen) {
      currentRow.value = modalApi.getData<SystemUserApi.User>() ?? null;
      formApi.resetForm();
    }
  },
});

const title = computed(() =>
  currentRow.value ? `重置密码 - ${currentRow.value.username}` : '重置密码',
);
</script>

<template>
  <Modal :title="title">
    <Form class="mx-4" />
  </Modal>
</template>
