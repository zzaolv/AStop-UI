package com.zeaolv.astop.ui.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * 列表筛选、排序与数据聚合等 CPU 计算使用的调度器。 生产环境固定为 [Dispatchers.Default]（离主线程）；单元测试可通过 `MainDispatcherRule`
 * 替换为不受限测试调度器。
 */
internal object AppDispatchers {
    @Volatile var compute: CoroutineDispatcher = Dispatchers.Default
}
