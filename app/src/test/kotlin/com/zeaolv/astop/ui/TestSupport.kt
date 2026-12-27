package com.zeaolv.astop.ui

import com.zeaolv.astop.ui.common.AppDispatchers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** 把 `Dispatchers.Main` 与计算调度器换成不受限的测试调度器，让 `viewModelScope` 在测试里同步执行。 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    override fun starting(description: Description) {
        val dispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(dispatcher)
        AppDispatchers.compute = dispatcher
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
        AppDispatchers.compute = Dispatchers.Default
    }
}
