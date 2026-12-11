/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.core.domain.network.NetworkResult
import com.gy.githubclient.core.mutation.MutationResult
import com.gy.githubclient.feature.devsettings.domain.model.AppInstallation
import com.gy.githubclient.feature.devsettings.domain.model.GpgKey
import com.gy.githubclient.feature.devsettings.domain.model.SshKey
import com.gy.githubclient.feature.devsettings.domain.usecase.AddGpgKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.AddSshKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteGpgKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteSshKeyUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListGpgKeysUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListInstallationsUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListSshKeysUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 开发者设置页的一次性提示，文案在 UI 层用字符串资源解析。 */
enum class DevSettingsMessage {
    ADDED,
    ADD_FAILED,
    DELETED,
    DELETE_FAILED,
    LOAD_FAILED,
}

data class DevSettingsUiState(
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val sshKeys: List<SshKey> = emptyList(),
    val gpgKeys: List<GpgKey> = emptyList(),
    val installations: List<AppInstallation> = emptyList(),
    /** 正在删除的条目 id，用于禁用按钮并显示进度。 */
    val busyKeyId: Long? = null,
    /** 正在提交新增公钥，用于禁用对话框确认按钮。 */
    val isSubmitting: Boolean = false,
)

/**
 * 开发者设置页状态。
 *
 * 三类资源并行拉取，任一失败就把整页置为失败态并给重试入口——
 * 部分成功反而让用户以为「我的 key 只有这几个」。
 */
@Suppress("LongParameterList") // 用例逐一显式注入（Koin 构造式 DI），超出阈值属预期
class DevSettingsViewModel(
    private val listSshKeys: ListSshKeysUseCase,
    private val deleteSshKey: DeleteSshKeyUseCase,
    private val addSshKeyUseCase: AddSshKeyUseCase,
    private val listGpgKeys: ListGpgKeysUseCase,
    private val deleteGpgKey: DeleteGpgKeyUseCase,
    private val addGpgKeyUseCase: AddGpgKeyUseCase,
    private val listInstallations: ListInstallationsUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DevSettingsUiState())
    val uiState: StateFlow<DevSettingsUiState> = _uiState.asStateFlow()

    private val _messages = Channel<DevSettingsMessage>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true, loadFailed = false) }
        viewModelScope.launch {
            when (val ssh = listSshKeys()) {
                is NetworkResult.Failure -> failLoad()
                is NetworkResult.Success -> {
                    val sshKeys = ssh.data
                    when (val gpg = listGpgKeys()) {
                        is NetworkResult.Failure -> failLoad()
                        is NetworkResult.Success -> {
                            val gpgKeys = gpg.data
                            when (val apps = listInstallations()) {
                                is NetworkResult.Failure -> failLoad()
                                is NetworkResult.Success ->
                                    _uiState.update {
                                        it.copy(
                                            isLoading = false,
                                            loadFailed = false,
                                            sshKeys = sshKeys,
                                            gpgKeys = gpgKeys,
                                            installations = apps.data,
                                        )
                                    }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun failLoad() {
        _uiState.update { it.copy(isLoading = false, loadFailed = true) }
        _messages.trySend(DevSettingsMessage.LOAD_FAILED)
    }

    /** 新增 SSH 公钥：成功后直接把服务端返回的对象追加进列表，避免整页重拉。 */
    fun addSshKey(
        title: String,
        key: String,
    ) {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = addSshKeyUseCase(title = title, key = key)
            when (result) {
                is MutationResult.Success ->
                    _uiState.update { it.copy(isSubmitting = false, sshKeys = it.sshKeys + result.value) }
                is MutationResult.Failure -> _uiState.update { it.copy(isSubmitting = false) }
            }
            val added = result is MutationResult.Success
            _messages.trySend(if (added) DevSettingsMessage.ADDED else DevSettingsMessage.ADD_FAILED)
        }
    }

    /** 新增 GPG 公钥。 */
    fun addGpgKey(armoredPublicKey: String) {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = addGpgKeyUseCase(armoredPublicKey = armoredPublicKey)
            when (result) {
                is MutationResult.Success ->
                    _uiState.update { it.copy(isSubmitting = false, gpgKeys = it.gpgKeys + result.value) }
                is MutationResult.Failure -> _uiState.update { it.copy(isSubmitting = false) }
            }
            val added = result is MutationResult.Success
            _messages.trySend(if (added) DevSettingsMessage.ADDED else DevSettingsMessage.ADD_FAILED)
        }
    }

    fun deleteKey(keyId: Long, isSsh: Boolean) {
        if (_uiState.value.busyKeyId != null) return
        _uiState.update { it.copy(busyKeyId = keyId) }
        viewModelScope.launch {
            val result =
                if (isSsh) {
                    deleteSshKey(keyId)
                } else {
                    deleteGpgKey(keyId)
                }
            when (result) {
                is MutationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            busyKeyId = null,
                            sshKeys = if (isSsh) it.sshKeys.filterNot { key -> key.id == keyId } else it.sshKeys,
                            gpgKeys = if (isSsh) it.gpgKeys else it.gpgKeys.filterNot { key -> key.id == keyId },
                        )
                    }
                    _messages.trySend(DevSettingsMessage.DELETED)
                }
                is MutationResult.Failure -> {
                    _uiState.update { it.copy(busyKeyId = null) }
                    _messages.trySend(DevSettingsMessage.DELETE_FAILED)
                }
            }
        }
    }
}
