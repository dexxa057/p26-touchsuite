package com.zinwa.p26touch;

import java.util.List;
import android.content.Context;

/** Full spellings, including alternatives for the same phonetic input. */
public final class Readings382 {
    public static void main(String[] args) throws Exception {
        boolean zh=Integer.getInteger("mask")==64;
        String[] cases=(zh?
                "nihao/你好 mingtian/明天 zhongguo/中国 beijing/北京 xiexie/谢谢 keyi/可以 "+
                "shijie/世界 shijie/时节 shijian/时间 shijian/实践 shijian/事件 gongzuo/工作 "+
                "pingguo/苹果 wanshang/晚上 zaijian/再见 tianqi/天气 dajia/大家 dianhua/电话 "+
                "yiyuan/医院 yiyuan/意愿 chengshi/城市 chengshi/诚实 zaoshang/早上 jiaotong/交通":
                "arigatou/ありがとう watashi/私 kyou/今日 kyou/京 ashita/明日 taberu/食べる "+
                "nihon/日本 toukyou/東京 kaisha/会社 shigoto/仕事 densha/電車 gakkou/学校 "+
                "tenki/天気 denwa/電話 shashin/写真 hashi/橋 hashi/箸 ame/雨 ame/飴 "+
                "kikan/期間 kikan/機関 kuruma/車 tomodachi/友達 yasumi/休み").split(" ");
        if(Boolean.getBoolean("context384")) cases=(zh?
                "今年/xiatian/夏天 联系/dizhi/地址 开车/shijian/时间 我有/shijian/实践 "+
                "国际/jichang/机场 旅游/jihua/计划 保护/huanjing/环境 改变/shijie/世界 "+
                "美好/shijie/时节 去/yiyuan/医院 表达/yiyuan/意愿 这个/chengshi/城市 "+
                "为人/chengshi/诚实 吃/pingguo/苹果 发/xiaoxi/消息 明天/zaoshang/早上 "+
                "明年/chunjie/春节 回复/youjian/邮件 晚上/jianmian/见面 今天/xiawu/下午 "+
                "喝/kafei/咖啡 你的/pengyou/朋友 你好/zaijian/再见 手机/haoma/号码":
                "電車の/jikan/時間 今週の/yotei/予定 行く/kikan/期間 行政/kikan/機関 "+
                "近くの/eki/駅 新しい/kaisha/会社 友達と/ryokou/旅行 交差点を/migi/右 "+
                "今夜の/tenki/天気 日本の/bunka/文化 東京の/daigaku/大学 故郷の/kawa/川 "+
                "家族の/shashin/写真 新しい/kuruma/車 すぐに/henji/返事 外は/ame/雨 "+
                "甘い/ame/飴 左の/hashi/橋 ご飯と/hashi/箸 仕事の/denwa/電話 "+
                "朝の/densha/電車 日本へ/ikitai/行きたい 学校の/sensei/先生 今日の/benkyou/勉強").split(" ");
        Prefs.learn=false;
        Prefs.scriptMode=zh?CjkEngine.SCRIPT_ZH:CjkEngine.SCRIPT_JA;
        GlideDecoder d=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !d.isReady();i++)Thread.sleep(10);
        if(!d.isReady() || cases.length!=24)throw new AssertionError();
        d.setActiveScriptMode(Prefs.scriptMode);
        for(String row:cases) {
            String[] pair=row.split("/");
            List<String> options=pair.length==3 ? d.predictPrefix(pair[1],"",pair[0],false,false,pair[0])
                    : d.predictPrefix(pair[0],"","",false,false);
            String expected=pair[pair.length-1];
            if(options.size()!=3)throw new AssertionError("tray");
            System.out.print(expected.equals(options.get(1))?'1':options.contains(expected)?'3':'0');
        }
        System.out.println();
        System.exit(0);
    }
}
