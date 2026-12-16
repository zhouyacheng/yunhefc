package com.yunhefc.auth.application;

import com.yunhefc.auth.domain.AppUser;
import com.yunhefc.auth.infrastructure.AppUserMapper;
import com.yunhefc.common.error.BusinessException;
import com.yunhefc.common.error.ErrorCode;

/** 账号行锁：生命周期编排与复活共用同一锁读入口与缺失报错。 */
final class UserRowLock {

    private UserRowLock() {
    }

    static AppUser lock(AppUserMapper userMapper, Long userId) {
        AppUser user = userMapper.lockById(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "账号不存在");
        }
        return user;
    }
}
