// Use the production gesture classifier without opening any real input device.
// A private pipe captures every event destined for the display or mouse.
#include <jni.h>
#define main unused_daemon_entrypoint
#include "../../daemon/p26_touchd.cpp"
#undef main

extern "C" JNIEXPORT jint JNICALL Java_local_p26_validation_ChatTrials_replay(
        JNIEnv* env, jclass, jintArray xy, jboolean editing, jint transition) {
    int n=env->GetArrayLength(xy);
    if (n<6 || n>64 || n%2) return -1;
    jint p[64];
    env->GetIntArrayRegion(xy,0,n,p);
    int fds[2];
    if(pipe2(fds,O_NONBLOCK|O_CLOEXEC)!=0) return -1;
    P26Daemon d;
    d.ufd_touch=d.ufd_mouse=fds[1];
    d.handle_client_line(editing ? "IME 1 1 0" : "IME 0 0 0");
    for(int i=0;i<n;i+=2) {
        if(i==2 && transition==1) d.handle_client_line("IME 0 0 0");
        if(i==2 && transition==2) d.on_client_disconnected();
        d.slots[0]={i+2<n,p[i],p[i+1],6,i+2<n?1:-1};
        d.process_touch_frame();
        usleep(16000);
    }
    close(fds[1]);
    input_event e{};
    int events=0;
    while(read(fds[0],&e,sizeof(e))==sizeof(e)) ++events;
    close(fds[0]);
    return events;
}
