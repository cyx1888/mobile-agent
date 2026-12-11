package com.notiradar.app.domain

internal object CampusDemo {
    fun messages(now: Long): List<CapturedNotification> {
        val course = "【演示】操作系统课程群"
        val lab = "【演示】智能系统实验群"
        val examples = listOf(
            Example(course, "陈老师", "明天操作系统课改到教三 201，请带实验讲义。"),
            Example(course, "陈老师", "操作系统实验报告从后天 17:00 提前到明天 17:00 截止，按学号命名 PDF 后提交。"),
            Example(lab, "周助教", "@所有人 明早 9:00 在实验楼 B305 集合，记得带学生证。"),
            Example(lab, "周助教", "实验数据记录请在后天 18:00 前上传到课程平台的实验区。"),
            Example("【演示】实习招聘短信", "招聘 HR", "请于明天 12:00 前回复确认，后天下午 3 点进行视频面试。", NotificationSource.SMS),
            Example(course, "李同学", "收到"),
            Example(course, "赵同学", "收到！"),
            Example(lab, "吴同学", "收到老师"),
            Example(lab, "孙同学", "收到"),
            Example(lab, "刘同学", "[表情]"),
        )
        return examples.mapIndexed { index, item ->
            CapturedNotification(item.source, item.group, item.sender, item.content, now - (examples.size - index) * 1_000L)
        }
    }

    private data class Example(
        val group: String,
        val sender: String,
        val content: String,
        val source: NotificationSource = NotificationSource.WECHAT,
    )
}
