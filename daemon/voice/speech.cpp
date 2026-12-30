#include <jni.h>
#include <whisper.h>
#include <memory>
#include <string>
#include <vector>

// No history, temp files, network provider or audio logging. Called from
// a single worker, whose Java owner checks the model digest first.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_zinwa_p26touch_OfflineVoice_decode(JNIEnv* env,jclass,jstring path,
                                          jstring language,jshortArray input,jint n) {
    if(!path || !language || !input || n<8000 || n>320000 || n>env->GetArrayLength(input))return nullptr;
    try {
        whisper_log_set([](ggml_log_level,const char*,void*){},nullptr);
        auto params=whisper_context_default_params();
        params.use_gpu=false;
        const char* model=env->GetStringUTFChars(path,nullptr);
        if(!model)return nullptr;
        std::unique_ptr<whisper_context,decltype(&whisper_free)> context(
            whisper_init_from_file_with_params(model,params),whisper_free);
        env->ReleaseStringUTFChars(path,model);
        if(!context)return nullptr;
        std::vector<jshort> pcm(n);
        env->GetShortArrayRegion(input,0,n,pcm.data());
        if(env->ExceptionCheck())return nullptr;
        std::vector<float> audio(n);
        for(int i=0;i<n;++i) audio[i]=pcm[i]/32768.f;
        auto settings=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        settings.n_threads=4;
        settings.translate=false;
        settings.no_context=true;
        settings.no_timestamps=true;
        settings.print_realtime=settings.print_progress=settings.print_timestamps=false;
        settings.suppress_blank=true;
        settings.temperature_inc=0;
        settings.language=env->GetStringUTFChars(language,nullptr);
        if(!settings.language)return nullptr;
        int ret=whisper_full(context.get(),settings,audio.data(),n);
        env->ReleaseStringUTFChars(language,settings.language);
        if(ret)return nullptr;
        std::string text;
        for(int i=0;i<whisper_full_n_segments(context.get());i++)
            text+=whisper_full_get_segment_text(context.get(),i);
        jbyteArray out=env->NewByteArray(text.size());
        if(out)env->SetByteArrayRegion(out,0,text.size(),reinterpret_cast<const jbyte*>(text.data()));
        return out;
    } catch(...) {return nullptr;}
}
