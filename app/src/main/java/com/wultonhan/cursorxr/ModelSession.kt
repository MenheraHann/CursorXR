package com.wultonhan.cursorxr

private val directControl=Regex("删除|清空|撤销|删掉|移除|去掉|拿掉|删了|放大衣|缩小衣")
internal fun localSceneControl(line:String):Boolean =
    directControl.containsMatchIn(line) || line in setOf("停","停止","停下","停一下","暂停","暂停播放","暂停视频","继续","继续播放",
        "继续播放视频","恢复播放","关闭视频","停止播放","关闭影片","上一步","回退","还原","返回上一步")

internal enum class ServiceAction { SETTINGS, OFFICIAL, PERSONAL, LOCAL, STATUS }

internal fun serviceAction(text: String): ServiceAction? {
    val s = text.lowercase().replace(Regex("[，。！？、,!?\\s]"),"")
        .removePrefix("请").removePrefix("帮我").replace(Regex("诶批艾|诶皮爱|爱皮爱|诶屁爱"),"api")
    return when (s) {
        "打开模型设置","打开设置","模型设置","打开服务设置","切换模型","切换服务","打开ai设置","设置模型","打开模式设置" -> ServiceAction.SETTINGS
        "使用官方api","切换到官方api","官方api","切换到官方","官方模式","使用官方服务","切换到官方服务","免费体验" -> ServiceAction.OFFICIAL
        "使用自己的api","使用我自己的api","使用个人api","切换到个人api","个人api","个人模式","使用个人服务","切换到个人服务","自己的api" -> ServiceAction.PERSONAL
        "取消联网","离线模式","切换到本地","切换本地","断开模型","关闭模型","切换本地模式" -> ServiceAction.LOCAL
        "查看服务状态","模型状态","服务状态","大模型状态","联网状态","检查模型","查看模型状态" -> ServiceAction.STATUS
        else -> null
    }
}
