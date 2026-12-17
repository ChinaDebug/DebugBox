package com.tvbox.kotlin.core.ui

import com.tvbox.kotlin.core.common.bean.DriveFolderFile

/**
 * 网盘目录读取结果：error 非空表示读取失败（认证/网络），供界面提示。
 */
data class DriveListResult(
    val files: List<DriveFolderFile> = emptyList(),
    val error: String? = null,
)

/**
 * 网盘文件浏览契约接口。
 *
 * feature:drive 模块通过此接口浏览网盘文件树，
 * 由 :app 模块提供实现（WebDAV / Alist / 本地）。
 */
interface DriveBrowser {

    /**
     * 列出指定网盘路径下的文件和文件夹。
     *
     * @param drive 网盘根节点（含配置信息）
     * @param path 当前路径节点，null 表示列出根目录
     * @return 子节点列表；读取失败时 [DriveListResult.error] 带失败原因
     */
    suspend fun listFiles(drive: DriveFolderFile, path: DriveFolderFile?): DriveListResult

    /**
     * 解析文件的可播放地址。
     *
     * Alist 的目录列表不返回直链，需要按文件路径单独换取；WebDAV/本地列表已带完整地址，直接返回。
     *
     * @param drive 网盘根节点（含配置信息）
     * @param file 目标文件节点
     * @return 可播放地址，解析失败返回 null
     */
    suspend fun resolveFileUrl(drive: DriveFolderFile, file: DriveFolderFile): String?
}
