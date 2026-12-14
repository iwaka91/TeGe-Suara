// One synth session at a time. Only the cancellation flag crosses threads.
#include "omnivoice.h"
#include <algorithm>
#include <atomic>
#include <cmath>
#include <exception>
#include <jni.h>
#include <string>
#include <vector>

namespace {
std::atomic<bool> stopped{false};
bool cancel(void *) { return stopped.load(); }
void quiet(ov_log_level, const char *, void *) {}
std::string utf(JNIEnv *e, jbyteArray a) {
    std::string v(e->GetArrayLength(a), '\0');
    if (!v.empty()) e->GetByteArrayRegion(a,0,v.size(),reinterpret_cast<jbyte*>(v.data()));
    return v;
}
void fail(JNIEnv *e, const char *message) {
    if (!e->ExceptionCheck())
        e->ThrowNew(e->FindClass("java/io/IOException"), message && *message ? message : "OmniVoice gagal memproses suara");
}
struct Output { ov_audio a{}; ~Output(){ ov_audio_free(&a); } };
}

extern "C" JNIEXPORT void JNICALL Java_id_tege_suara_Engine_stop(JNIEnv*,jclass,jboolean b) {
    stopped.store(b);
}
extern "C" JNIEXPORT void JNICALL Java_id_tege_suara_Engine_close(JNIEnv*,jclass,jlong ctx) {
    if (ctx) ov_free(reinterpret_cast<ov_context*>(ctx));
}
extern "C" JNIEXPORT jlong JNICALL Java_id_tege_suara_Engine_open(JNIEnv* e,jclass,jbyteArray base,jbyteArray codec) {
    try {
        ov_log_set(quiet,nullptr);
        auto model=utf(e,base), tokenizer=utf(e,codec);
        ov_init_params p{};
        ov_init_default_params(&p);
        p.model_path=model.c_str();
        p.codec_path=tokenizer.c_str();
        p.device="CPU";
        auto ctx=ov_init(&p);
        if (!ctx) fail(e,ov_last_error());
        return reinterpret_cast<jlong>(ctx);
    } catch (const std::exception &x) { fail(e,x.what()); return 0; }
}
extern "C" JNIEXPORT jshortArray JNICALL Java_id_tege_suara_Engine_speak(
    JNIEnv *e,jclass,jlong handle,jbyteArray text,jbyteArray lang,jbyteArray style,
    jint steps,jint seed,jfloatArray ref,jbyteArray transcript) {
    try {
        auto t=utf(e,text), l=utf(e,lang), s=utf(e,style), r=utf(e,transcript);
        ov_tts_params p{};
        ov_tts_default_params(&p);
        p.text=t.c_str(); p.lang=l.c_str(); p.instruct=s.c_str();
        p.mg_num_step=steps; p.mg_seed=seed; p.cancel=cancel;
        p.chunk_duration_sec=10; p.chunk_threshold_sec=15;
        std::vector<float> samples;
        if (ref) {
            samples.resize(e->GetArrayLength(ref));
            e->GetFloatArrayRegion(ref,0,samples.size(),samples.data());
            p.ref_audio_24k=samples.data(); p.ref_n_samples=samples.size(); p.ref_text=r.c_str();
        }
        Output out;
        auto rc=ov_synthesize(reinterpret_cast<ov_context*>(handle), &p, &out.a);
        if (stopped.load()) { fail(e,"Proses dibatalkan"); return nullptr; }
        if (rc!=OV_STATUS_OK) { fail(e,ov_last_error()); return nullptr; }
        if (!out.a.samples || out.a.sample_rate!=24000 || out.a.n_samples<1000 || out.a.channels!=1) {
            fail(e,"Keluaran audio tidak valid"); return nullptr;
        }
        std::vector<jshort> pcm(out.a.n_samples);
        int peak=0;
        for (int i=0;i<out.a.n_samples;++i) {
            float x=out.a.samples[i];
            if (!std::isfinite(x)) { fail(e,"Sampel rusak, coba ubah karakter suara"); return nullptr; }
            pcm[i]=std::lround(std::clamp(x,-1.f,1.f)*32767.f);
            peak=std::max(peak,std::abs(int(pcm[i])));
        }
        if (peak<32) { fail(e,"Audio senyap, coba naikkan langkah"); return nullptr; }
        auto a=e->NewShortArray(pcm.size());
        if(a) e->SetShortArrayRegion(a,0,pcm.size(),pcm.data());
        return a;
    } catch(const std::exception &x) { fail(e,x.what()); return nullptr; }
}
