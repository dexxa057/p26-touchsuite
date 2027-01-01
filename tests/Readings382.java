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
        Prefs.learn=false;
        Prefs.scriptMode=zh?CjkEngine.SCRIPT_ZH:CjkEngine.SCRIPT_JA;
        GlideDecoder d=GlideDecoder.get(new Context());
        for(int i=0;i<2000 && !d.isReady();i++)Thread.sleep(10);
        if(!d.isReady() || cases.length!=24)throw new AssertionError();
        d.setActiveScriptMode(Prefs.scriptMode);
        for(String row:cases) {
            String[] pair=row.split("/");
            List<String> options=d.predictPrefix(pair[0],"","",false,false);
            if(options.size()!=3)throw new AssertionError("tray");
            System.out.print(pair[1].equals(options.get(1))?'1':options.contains(pair[1])?'3':'0');
        }
        System.out.println();
        System.exit(0);
    }
}
