package com.tvbox.kotlin.core.common.bean

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** 单条 EPG 节目信息 */
class Epginfo {

    var startdateTime: Date? = null
    var enddateTime: Date? = null
    var datestart: Int = 0
    var dateend: Int = 0
    var title: String? = null
    var originStart: String? = null
    var originEnd: String? = null
    var start: String? = null
    var end: String? = null
    var index: Int = 0
    var epgDate: Date? = null
    var currentEpgDate: String? = null

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    constructor(
        date: Date,
        str: String?,
        date1: Date,
        str1: String?,
        str2: String?,
        pos: Int
    ) {
        epgDate = date
        currentEpgDate = timeFormat.format(date)
        title = str
        originStart = str1
        originEnd = str2
        index = pos
        val gmtFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        gmtFormat.timeZone = TimeZone.getTimeZone("GMT+8:00")
        val userFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault())
        userFormat.timeZone = TimeZone.getDefault()
        val dateStr = gmtFormat.format(date1)
        // 解析失败回退到节目单日期，避免把空值写入时间字段
        val startDate = userFormat.parse("$dateStr $str1:00 GMT+8:00", ParsePosition(0)) ?: date1
        var endDate = userFormat.parse("$dateStr $str2:00 GMT+8:00", ParsePosition(0)) ?: date1
        if (endDate.before(startDate)) {
            val calendar = Calendar.getInstance()
            calendar.time = endDate
            calendar.add(Calendar.DAY_OF_MONTH, 1)
            endDate = calendar.time
        }
        startdateTime = startDate
        enddateTime = endDate
        val zoneFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        start = zoneFormat.format(startDate)
        end = zoneFormat.format(endDate)
        datestart = start!!.replace(":", "").toIntOrNull() ?: 0
        dateend = end!!.replace(":", "").toIntOrNull() ?: 0
    }
}
