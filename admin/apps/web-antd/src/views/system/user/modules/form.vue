<script lang="ts" setup>
import type { VbenFormSchema } from '#/adapter/form';
import type { SystemUserApi } from '#/api';

import { computed, nextTick, ref } from 'vue';

import { useVbenModal } from '@vben/common-ui';
import { useUserStore } from '@vben/stores';

import { message } from 'ant-design-vue';

import { useVbenForm, z } from '#/adapter/form';
import { createUserApi, getRoleOptionsApi, updateUserApi } from '#/api';

const emit = defineEmits<{ success: [] }>();

const userStore = useUserStore();

const isEdit = ref(false);
const currentRow = ref<null | SystemUserApi.User>(null);
const roleOptions = ref<{ disabled: boolean; label: string; value: string }[]>(
  [],
);

/** 后端有 SELF_LOCKOUT 保护，前端同步禁用状态与角色，避免提交必然失败的修改 */
const isSelf = computed(
  () =>
    !!currentRow.value &&
    userStore.userInfo?.userId !== undefined &&
    String(currentRow.value.id) === String(userStore.userInfo.userId),
);

const isAdmin = computed(() => userStore.userRoles.includes('ADMIN'));

function buildSchema(edit: boolean): VbenFormSchema[] {
  const schema: VbenFormSchema[] = [
    {
      component: 'Input',
      componentProps: {
        disabled: edit,
        placeholder: '登录用户名，创建后不可修改',
      },
      fieldName: 'username',
      label: '用户名',
      rules: z
        .string()
        .min(3, { message: '用户名至少 3 个字符' })
        .max(32, { message: '用户名最多 32 个字符' })
        .regex(/^[A-Za-z0-9][A-Za-z0-9_.-]*$/, {
          message:
            '用户名需以字母或数字开头，仅可包含字母、数字、下划线、点或短横线',
        }),
    },
  ];

  if (!edit) {
    schema.push({
      component: 'InputPassword',
      componentProps: {
        placeholder: '初始密码，8-64 位',
      },
      fieldName: 'password',
      label: '密码',
      rules: z
        .string()
        .min(8, { message: '密码至少 8 位' })
        .max(64, { message: '密码最多 64 位' })
        .refine((value) => new TextEncoder().encode(value).length <= 72, {
          message: '密码 UTF-8 编码后不能超过 72 字节',
        }),
    });
  }

  schema.push(
    {
      component: 'Input',
      componentProps: {
        placeholder: '显示名称，可留空',
      },
      fieldName: 'nickname',
      label: '昵称',
      rules: z.string().max(64, { message: '昵称最多 64 个字符' }).optional(),
    },
    {
      component: 'RadioGroup',
      componentProps: {
        disabled: edit && isSelf.value,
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
      component: 'Select',
      componentProps: {
        class: 'w-full',
        disabled: edit && isSelf.value,
        mode: 'multiple',
        optionFilterProp: 'label',
        options: roleOptions.value,
        placeholder: edit ? '请选择角色' : '不选则默认分配 USER 角色',
        showSearch: true,
      },
      fieldName: 'roleCodes',
      label: '角色',
      rules: z
        .array(z.string())
        .max(20, { message: '一个用户最多分配 20 个角色' })
        .nullish(),
    },
  );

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
        // 编辑自己时只能改昵称：角色与状态会被后端以 SELF_LOCKOUT 拒绝
        await updateUserApi(
          currentRow.value.id,
          isSelf.value
            ? { nickname: values.nickname }
            : {
                nickname: values.nickname,
                roleCodes: values.roleCodes ?? [],
                status: values.status,
              },
        );
        message.success('用户已更新');
      } else {
        await createUserApi({
          nickname: values.nickname,
          password: values.password,
          // 不选角色时省略该字段，后端会套默认角色 USER；显式传空数组等于「零角色」。
          roleCodes: values.roleCodes?.length ? values.roleCodes : undefined,
          status: values.status,
          // 后端会把用户名统一转小写，这里先归一，避免创建后与输入不一致。
          username: String(values.username ?? '')
            .trim()
            .toLowerCase(),
        });
        message.success('用户已创建');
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
    const data = modalApi.getData<SystemUserApi.User>();
    currentRow.value = data ?? null;
    isEdit.value = !!data?.id;

    await loadRoleOptions(data?.roleCodes ?? []);

    await nextTick();
    formApi.setState({ schema: buildSchema(isEdit.value) });
    await nextTick();
    formApi.resetForm();
    await nextTick();

    if (data) {
      formApi.setValues({
        nickname: data.nickname,
        roleCodes: data.roleCodes ?? [],
        status: data.status,
        username: data.username,
      });
    } else {
      formApi.setValues({ roleCodes: [], status: 'ENABLED' });
    }
  },
});

async function loadRoleOptions(assignedCodes: string[] = []) {
  try {
    const options = await getRoleOptionsApi({ limit: 50 });
    // /roles/options 的 value 是角色数字 id，code 才是角色编码；
    // 用户的 roleCodes 需要提交角色编码，因此这里用 code 作为提交值。
    const list: { disabled: boolean; label: string; value: string }[] = [];
    const loaded = new Set<string>();
    for (const item of options) {
      const code = item.code ?? item.description;
      if (!code) {
        continue;
      }
      loaded.add(code);
      list.push({
        // 只有管理员能授予 ADMIN，非管理员看到的该项置灰
        disabled: item.disabled || (!isAdmin.value && code === 'ADMIN'),
        label: `${item.label} (${code})`,
        value: code,
      });
    }
    // 用户身上已禁用或未返回的角色也要显示出来，否则回填时看不到，
    // 用户既无法确认也无法移除
    for (const code of assignedCodes) {
      if (!loaded.has(code)) {
        list.push({
          disabled: false,
          label: `${code} (已禁用或未加载)`,
          value: code,
        });
      }
    }
    roleOptions.value = list;
  } catch {
    // 错误提示已由请求拦截器统一处理
  }
}

const title = computed(() => (isEdit.value ? '编辑用户' : '新增用户'));
</script>

<template>
  <Modal :title="title">
    <Form class="mx-4" />
  </Modal>
</template>
