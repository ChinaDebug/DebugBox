package com.tvbox.kotlin.core.common.bean

import org.json.JSONArray
import org.json.JSONObject

/** 网盘播放会话中的文件引用：只保留解析直链所需信息，不预存临时直链 */
data class DrivePlayFile(
    val name: String,
    val fileType: String? = null,
    val fileUrl: String? = null,
)

/** 网盘临时播放会话：仅保存选集/字幕解析上下文，不预存直链，不参与历史与进度持久化 */
data class DrivePlaySession(
    val drive: DriveFolderFile.DriveInfo,
    val folderPath: List<String>,
    val episodes: List<DrivePlayFile>,
    val subtitles: List<DrivePlayFile>,
) {

    fun createDriveNode(): DriveFolderFile = DriveFolderFile(drive)

    fun createFileNode(file: DrivePlayFile, root: DriveFolderFile = createDriveNode()): DriveFolderFile =
        DriveFolderFile(
            parent = root,
            name = file.name,
            version = 0,
            isFile = true,
            fileType = file.fileType,
            lastModifiedDate = null,
        ).apply {
            setAccessingPath(folderPath.toTypedArray())
            fileUrl = file.fileUrl
        }

    fun encode(): String = JSONObject().apply {
        put("drive", JSONObject().apply {
            put("id", drive.id)
            put("name", drive.name ?: "")
            put("type", drive.type)
            put("configJson", drive.configJson ?: "")
        })
        put("folderPath", JSONArray(folderPath))
        put("episodes", JSONArray().apply { episodes.forEach { put(it.toJson()) } })
        put("subtitles", JSONArray().apply { subtitles.forEach { put(it.toJson()) } })
    }.toString()

    companion object {

        fun decode(raw: String?): DrivePlaySession? {
            if (raw.isNullOrEmpty()) return null
            return runCatching {
                val obj = JSONObject(raw)
                val driveObj = obj.optJSONObject("drive") ?: return null
                val drive = DriveFolderFile.DriveInfo(
                    id = driveObj.optInt("id"),
                    name = driveObj.optString("name").ifEmpty { null },
                    type = driveObj.optInt("type"),
                    configJson = driveObj.optString("configJson").ifEmpty { null },
                )
                DrivePlaySession(
                    drive = drive,
                    folderPath = obj.optJSONArray("folderPath").toStringList(),
                    episodes = obj.optJSONArray("episodes").toFiles(),
                    subtitles = obj.optJSONArray("subtitles").toFiles(),
                )
            }.getOrNull()
        }

        private fun DrivePlayFile.toJson(): JSONObject = JSONObject().apply {
            put("name", name)
            put("fileType", fileType ?: "")
            put("fileUrl", fileUrl ?: "")
        }

        private fun JSONArray?.toFiles(): List<DrivePlayFile> {
            if (this == null) return emptyList()
            val list = ArrayList<DrivePlayFile>(length())
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val name = obj.optString("name")
                if (name.isEmpty()) continue
                list.add(
                    DrivePlayFile(
                        name = name,
                        fileType = obj.optString("fileType").ifEmpty { null },
                        fileUrl = obj.optString("fileUrl").ifEmpty { null },
                    )
                )
            }
            return list
        }

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            val list = ArrayList<String>(length())
            for (i in 0 until length()) {
                val value = optString(i)
                if (value.isNotEmpty()) list.add(value)
            }
            return list
        }
    }
}
