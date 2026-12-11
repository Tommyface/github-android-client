/*
 * Copyright (c) 2026 GitHub Android Client
 * Licensed under the Apache License, Version 2.0
 */

package com.gy.githubclient.feature.devsettings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gy.githubclient.feature.devsettings.domain.manifest.CreatedApp
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestCallbackOutcome
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestExchangeResult
import com.gy.githubclient.feature.devsettings.domain.manifest.ManifestFailure
import com.gy.githubclient.feature.devsettings.domain.usecase.AwaitManifestCallbackUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.DeleteCreatedAppUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ExchangeManifestCodeUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ListCreatedAppsUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.PrepareManifestFlowUseCase
import com.gy.githubclient.feature.devsettings.domain.usecase.ReleaseManifestCallbackUseCase
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val DEFAULT_APP_NAME = "GitHub Workbench"

/** 流程阶段。等待回调是异步的，所以必须显式区分「等浏览器」与「换凭据」。 */
sealed interface ManifestPhase {
    data object Idle : ManifestPhase

    data object Preparing : ManifestPhase

    data class Waiting(
        val port: Int,
    ) : ManifestPhase

    data object Exchanging : ManifestPhase

    data class Succeeded(
        val app: CreatedApp,
    ) : ManifestPhase

    data class Failed(
        val failure: ManifestFailure,
    ) : ManifestPhase
}

data class ManifestFlowUiState(
    val phase: ManifestPhase = ManifestPhase.Idle,
    val appName: String = DEFAULT_APP_NAME,
    val allowWrite: Boolean = false,
    val createdApps: List<CreatedApp> = emptyList(),
) {
    val isBusy: Boolean
        get() = phase is ManifestPhase.Preparing || phase is ManifestPhase.Waiting || phase is ManifestPhase.Exchanging
}

@Suppress("LongParameterList") // 用例逐一显式注入（Koin 构造式 DI），超出阈值属预期
class ManifestFlowViewModel(
    private val prepareFlow: PrepareManifestFlowUseCase,
    private val awaitCallback: AwaitManifestCallbackUseCase,
    private val exchangeCode: ExchangeManifestCodeUseCase,
    private val releaseCallback: ReleaseManifestCallbackUseCase,
    private val listCreatedApps: ListCreatedAppsUseCase,
    private val deleteCreatedApp: DeleteCreatedAppUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ManifestFlowUiState(createdApps = listCreatedApps()))
    val uiState: StateFlow<ManifestFlowUiState> = _uiState.asStateFlow()

    /** 浏览器要打开的地址；由 UI 层用 UriHandler 消费，ViewModel 不碰 Activity。 */
    private val _browserTargets = Channel<String>(Channel.BUFFERED)
    val browserTargets = _browserTargets.receiveAsFlow()

    fun updateName(value: String) {
        _uiState.update { it.copy(appName = value.take(MAX_NAME_LENGTH)) }
    }

    fun updateAllowWrite(value: Boolean) {
        _uiState.update { it.copy(allowWrite = value) }
    }

    fun start() {
        val snapshot = _uiState.value
        if (snapshot.isBusy) return
        val name = snapshot.appName.trim().ifEmpty { DEFAULT_APP_NAME }
        _uiState.update { it.copy(phase = ManifestPhase.Preparing) }
        viewModelScope.launch {
            val launch = prepareFlow(appName = name, allowWrite = snapshot.allowWrite)
            if (launch == null) {
                _uiState.update { it.copy(phase = ManifestPhase.Failed(ManifestFailure.PORT_UNAVAILABLE)) }
                return@launch
            }
            _browserTargets.trySend(launch.url)
            _uiState.update { it.copy(phase = ManifestPhase.Waiting(port = launch.port)) }
            when (val outcome = awaitCallback(launch.state)) {
                is ManifestCallbackOutcome.Received -> exchange(outcome.callback.code)
                is ManifestCallbackOutcome.Timeout -> fail(ManifestFailure.CALLBACK_TIMEOUT)
                is ManifestCallbackOutcome.Failed -> fail(outcome.reason)
            }
        }
    }

    private suspend fun exchange(code: String) {
        _uiState.update { it.copy(phase = ManifestPhase.Exchanging) }
        when (val result = exchangeCode(code)) {
            is ManifestExchangeResult.Success -> {
                _uiState.update {
                    it.copy(phase = ManifestPhase.Succeeded(result.app), createdApps = listCreatedApps())
                }
            }
            is ManifestExchangeResult.Failure -> fail(result.reason)
        }
    }

    private fun fail(failure: ManifestFailure) {
        _uiState.update { it.copy(phase = ManifestPhase.Failed(failure)) }
    }

    /** 用户主动取消：必须关掉 socket，否则端口一直被占，下次绑定会失败。 */
    fun cancel() {
        releaseCallback()
        _uiState.update { it.copy(phase = ManifestPhase.Idle) }
    }

    fun reset() {
        _uiState.update { it.copy(phase = ManifestPhase.Idle) }
    }

    /** 只删本机凭据，GitHub 上的 App 本体不动，文案里要说清楚。 */
    fun deleteLocal(appId: Long) {
        deleteCreatedApp(appId)
        _uiState.update { it.copy(createdApps = listCreatedApps()) }
    }

    override fun onCleared() {
        releaseCallback()
        super.onCleared()
    }

    private companion object {
        const val MAX_NAME_LENGTH = 40
    }
}
