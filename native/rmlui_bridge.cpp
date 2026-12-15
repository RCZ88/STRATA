// =============================================================================
// STRATA R13 UI PROTOTYPE A - RmlUi 6.0 JNI bridge.
//
// Purpose (STRATA Master Engineering Directive section 2.2): let the RmlUi
// candidate render INSIDE the existing STRATA OpenGL context so the UI
// technology comparison is measured against the real game, not a demo app.
//
// Contract with the Java side (bf.ui.prototype.RmlHost):
//   - every call happens on the thread that owns the GL context (the game
//     main thread, exactly like every other renderer subsystem);
//   - all GL entry points are resolved through the process' already-loaded
//     libGL (the game created the context through LWJGL/GLFW beforehand);
//   - failure is reported as negative return codes, never as exceptions
//     across the boundary; the Java side logs and degrades.
//
// What is intentionally NOT here (documented for the comparison report):
//   - image/texture file loading (RCSS decorative images): the prototype
//     screens are colour/gradient/typography driven, so LoadTexture
//     returns "unsupported" instead of embedding a PNG decoder.
//   - Windows: see scripts/r13/build_rml_bridge.sh - this library is built
//     for the Linux reference environment; cross-compilation cost is part
//     of the packaging measurement, not hidden.
// =============================================================================

#include <jni.h>
#include <RmlUi/Core.h>
#include <RmlUi/Core/Context.h>
#include <RmlUi/Core/ElementDocument.h>
#include <RmlUi/Core/Element.h>
#include <RmlUi/Core/Input.h>
#include <RmlUi/Core/SystemInterface.h>
#include <RmlUi/Core/RenderInterface.h>
#include <RmlUi/Core/DataModelHandle.h>
#include <RmlUi/Core/DataTypeRegister.h>

#include <dlfcn.h>
#include <chrono>
#include <cstdio>
#include <fstream>
#include <cstring>
#include <map>
#include <string>
#include <vector>

// ---------------------------------------------------------------------------
// GL typedefs + constants (subset; resolved from libGL at runtime).
// ---------------------------------------------------------------------------
typedef unsigned int GLenum, GLuint;
typedef int GLint, GLsizei;
typedef float GLfloat;
typedef char GLchar;
typedef unsigned char GLboolean;

#define GL_ARRAY_BUFFER 0x8892
#define GL_ELEMENT_ARRAY_BUFFER 0x8893
#define GL_STATIC_DRAW 0x88E4
#define GL_TEXTURE_2D 0x0DE1
#define GL_RGBA8 0x8058
#define GL_RGBA 0x1908
#define GL_UNSIGNED_BYTE 0x1401
#define GL_UNSIGNED_INT 0x1405
#define GL_TRIANGLES 0x0004
#define GL_FLOAT 0x1406
#define GL_TEXTURE0 0x84C0
#define GL_TEXTURE_MIN_FILTER 0x2801
#define GL_TEXTURE_MAG_FILTER 0x2800
#define GL_TEXTURE_WRAP_S 0x2802
#define GL_TEXTURE_WRAP_T 0x2803
#define GL_LINEAR 0x2601
#define GL_CLAMP_TO_EDGE 0x812F
#define GL_SCISSOR_TEST 0x0C11
#define GL_BLEND 0x0BE2
#define GL_DEPTH_TEST 0x0B71
#define GL_SRC_ALPHA 0x0302
#define GL_ONE_MINUS_SRC_ALPHA 0x0303
#define GL_ONE 0x0001
#define GL_VERTEX_SHADER 0x8B31
#define GL_FRAGMENT_SHADER 0x8B30
#define GL_COMPILE_STATUS 0x8B81
#define GL_LINK_STATUS 0x8B82

static void (*g_glEnable)(GLenum);
static void (*g_glDisable)(GLenum);
static GLboolean (*g_glIsEnabled)(GLenum);
static void (*g_glScissor)(GLint, GLint, GLsizei, GLsizei);
static void (*g_glGenVertexArrays)(GLsizei, GLuint*);
static void (*g_glBindVertexArray)(GLuint);
static void (*g_glGenBuffers)(GLsizei, GLuint*);
static void (*g_glBindBuffer)(GLenum, GLuint);
static void (*g_glBufferData)(GLenum, long, const void*, GLenum);
static void (*g_glEnableVertexAttribArray)(GLuint);
static void (*g_glVertexAttribPointer)(GLuint, GLint, GLenum, GLboolean, GLsizei, long);
static void (*g_glDrawElements)(GLenum, GLsizei, GLenum, const void*);
static GLuint (*g_glCreateShader)(GLenum);
static void (*g_glShaderSource)(GLuint, GLsizei, const GLchar* const*, const GLint*);
static void (*g_glCompileShader)(GLuint);
static void (*g_glGetShaderiv)(GLuint, GLenum, GLint*);
static void (*g_glGetShaderInfoLog)(GLuint, GLsizei, GLsizei*, GLchar*);
static GLuint (*g_glCreateProgram)();
static void (*g_glAttachShader)(GLuint, GLuint);
static void (*g_glLinkProgram)(GLuint);
static void (*g_glGetProgramiv)(GLuint, GLenum, GLint*);
static void (*g_glGetProgramInfoLog)(GLuint, GLsizei, GLsizei*, GLchar*);
static GLint (*g_glGetUniformLocation)(GLuint, const GLchar*);
static void (*g_glUniformMatrix4fv)(GLint, GLsizei, GLboolean, const GLfloat*);
static void (*g_glUniform1i)(GLint, GLint);
static void (*g_glUniform2f)(GLint, GLfloat, GLfloat);
static void (*g_glUniform4f)(GLint, GLfloat, GLfloat, GLfloat, GLfloat);
static void (*g_glUseProgram)(GLuint);
static void (*g_glGenTextures)(GLsizei, GLuint*);
static void (*g_glBindTexture)(GLenum, GLuint);
static void (*g_glTexImage2D)(GLenum, GLint, GLint, GLsizei, GLsizei, GLint, GLenum, GLenum, const void*);
static void (*g_glTexParameteri)(GLenum, GLenum, GLint);
static void (*g_glActiveTexture)(GLenum);
static void (*g_glGetIntegerv)(GLenum, GLint*);
static void (*g_glDeleteTextures)(GLsizei, const GLuint*);
static void (*g_glDeleteBuffers)(GLsizei, const GLuint*);
static void (*g_glDeleteVertexArrays)(GLsizei, const GLuint*);
static void (*g_glBlendFuncSeparate)(GLenum, GLenum, GLenum, GLenum);
static void (*g_glBlendFunc)(GLenum, GLenum);

struct GlFunc { const char* name; void** ptr; };

static bool load_gl() {
    static const GlFunc funcs[] = {
        {"glEnable", (void**)&g_glEnable}, {"glDisable", (void**)&g_glDisable},
        {"glIsEnabled", (void**)&g_glIsEnabled}, {"glScissor", (void**)&g_glScissor},
        {"glGenVertexArrays", (void**)&g_glGenVertexArrays}, {"glBindVertexArray", (void**)&g_glBindVertexArray},
        {"glGenBuffers", (void**)&g_glGenBuffers}, {"glBindBuffer", (void**)&g_glBindBuffer},
        {"glBufferData", (void**)&g_glBufferData}, {"glEnableVertexAttribArray", (void**)&g_glEnableVertexAttribArray},
        {"glVertexAttribPointer", (void**)&g_glVertexAttribPointer}, {"glDrawElements", (void**)&g_glDrawElements},
        {"glCreateShader", (void**)&g_glCreateShader}, {"glShaderSource", (void**)&g_glShaderSource},
        {"glCompileShader", (void**)&g_glCompileShader}, {"glGetShaderiv", (void**)&g_glGetShaderiv},
        {"glGetShaderInfoLog", (void**)&g_glGetShaderInfoLog}, {"glCreateProgram", (void**)&g_glCreateProgram},
        {"glAttachShader", (void**)&g_glAttachShader}, {"glLinkProgram", (void**)&g_glLinkProgram},
        {"glGetProgramiv", (void**)&g_glGetProgramiv}, {"glGetProgramInfoLog", (void**)&g_glGetProgramInfoLog},
        {"glGetUniformLocation", (void**)&g_glGetUniformLocation},
        {"glUniformMatrix4fv", (void**)&g_glUniformMatrix4fv}, {"glUniform1i", (void**)&g_glUniform1i},
        {"glUniform4f", (void**)&g_glUniform4f}, {"glUniform2f", (void**)&g_glUniform2f},
        {"glUseProgram", (void**)&g_glUseProgram},
        {"glGenTextures", (void**)&g_glGenTextures}, {"glBindTexture", (void**)&g_glBindTexture},
        {"glTexImage2D", (void**)&g_glTexImage2D}, {"glTexParameteri", (void**)&g_glTexParameteri},
        {"glActiveTexture", (void**)&g_glActiveTexture}, {"glGetIntegerv", (void**)&g_glGetIntegerv},
        {"glDeleteTextures", (void**)&g_glDeleteTextures}, {"glDeleteBuffers", (void**)&g_glDeleteBuffers},
        {"glDeleteVertexArrays", (void**)&g_glDeleteVertexArrays},
        {"glBlendFuncSeparate", (void**)&g_glBlendFuncSeparate}, {"glBlendFunc", (void**)&g_glBlendFunc},
    };
    void* handle = dlopen("libGL.so.1", RTLD_NOW | RTLD_GLOBAL);
    if (!handle) handle = dlopen("libGL.so", RTLD_NOW | RTLD_GLOBAL);
    if (!handle) return false;
    for (const GlFunc& f : funcs) {
        *f.ptr = dlsym(handle, f.name);
        if (!*f.ptr) { fprintf(stderr, "[rml-bridge] missing GL symbol %s\n", f.name); return false; }
    }
    return true;
}

// ---------------------------------------------------------------------------
// System interface.
// ---------------------------------------------------------------------------
class BridgeSystemInterface : public Rml::SystemInterface {
public:
    double GetElapsedTime() override {
        using namespace std::chrono;
        return duration_cast<duration<double>>(steady_clock::now() - boot).count();
    }
    bool LogMessage(Rml::Log::Type type, const Rml::String& message) override {
        const char* tag = type == Rml::Log::LT_ERROR ? "ERROR" : (type == Rml::Log::LT_WARNING ? "WARN" : "INFO");
        fprintf(stderr, "[rml-bridge][%s] %s\n", tag, message.c_str());
        return true;
    }
private:
    std::chrono::steady_clock::time_point boot = std::chrono::steady_clock::now();
};

// ---------------------------------------------------------------------------
// Render interface. Mirrors RmlUi's sample GL3 renderer approach:
// premultiplied-alpha blending, compiled geometry (VAO+VBO+IBO), glyph
// atlas textures generated by the font engine, scissor clipping, and a
// shader honouring RmlUi's transform stack.
// ---------------------------------------------------------------------------
struct CompiledGeo {
    GLuint vao = 0, vbo = 0, ibo = 0;
    GLsizei index_count = 0;
};

class BridgeRenderInterface : public Rml::RenderInterface {
public:
    Rml::CompiledGeometryHandle CompileGeometry(Rml::Span<const Rml::Vertex> vertices,
                                                Rml::Span<const int> indices) override {
        CompiledGeo* geo = new CompiledGeo();
        g_glGenVertexArrays(1, &geo->vao);
        g_glGenBuffers(1, &geo->vbo);
        g_glGenBuffers(1, &geo->ibo);
        g_glBindVertexArray(geo->vao);
        // Rml vertex: position (2f), colour (RGBA8 premultiplied), texcoord (2f)
        struct GpuVertex { float x, y; unsigned char r, g, b, a; float u, v; };
        std::vector<GpuVertex> verts(vertices.size());
        for (size_t i = 0; i < vertices.size(); i++) {
            verts[i].x = vertices[i].position.x;
            verts[i].y = vertices[i].position.y;
            verts[i].r = vertices[i].colour.red;
            verts[i].g = vertices[i].colour.green;
            verts[i].b = vertices[i].colour.blue;
            verts[i].a = vertices[i].colour.alpha;
            verts[i].u = vertices[i].tex_coord.x;
            verts[i].v = vertices[i].tex_coord.y;
        }
        g_glBindBuffer(GL_ARRAY_BUFFER, geo->vbo);
        g_glBufferData(GL_ARRAY_BUFFER, (long)(verts.size() * sizeof(GpuVertex)), verts.data(), GL_STATIC_DRAW);
        g_glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, geo->ibo);
        g_glBufferData(GL_ELEMENT_ARRAY_BUFFER, (long)(indices.size() * sizeof(int)), indices.data(), GL_STATIC_DRAW);
        g_glEnableVertexAttribArray(0);
        g_glVertexAttribPointer(0, 2, GL_FLOAT, 0, sizeof(GpuVertex), 0);
        g_glEnableVertexAttribArray(1);
        g_glVertexAttribPointer(1, 4, GL_UNSIGNED_BYTE, 1, sizeof(GpuVertex), 8);
        g_glEnableVertexAttribArray(2);
        g_glVertexAttribPointer(2, 2, GL_FLOAT, 0, sizeof(GpuVertex), 12);
        g_glBindVertexArray(0);
        geo->index_count = (GLsizei)indices.size();
        return (Rml::CompiledGeometryHandle)geo;
    }

    void RenderGeometry(Rml::CompiledGeometryHandle geometry, Rml::Vector2f translation,
                        Rml::TextureHandle texture) override {
        CompiledGeo* geo = (CompiledGeo*)geometry;
        g_glUseProgram(program);
        g_glUniform4f(u_translate, translation.x, translation.y, 0.0f, 0.0f);
        g_glUniform2f(u_res, (GLfloat)viewport_w, (GLfloat)viewport_h);
        g_glUniformMatrix4fv(u_transform, 1, 0, transform_ptr ? transform_ptr : identity);
        g_glUniform1i(u_texture_mode, texture != 0 ? 1 : 0);
        if (texture != 0) {
            g_glActiveTexture(GL_TEXTURE0);
            g_glBindTexture(GL_TEXTURE_2D, (GLuint)(uintptr_t)texture);
        }
        g_glBindVertexArray(geo->vao);
        g_glDrawElements(GL_TRIANGLES, geo->index_count, GL_UNSIGNED_INT, nullptr);
        g_glBindVertexArray(0);
    }

    void ReleaseGeometry(Rml::CompiledGeometryHandle geometry) override {
        CompiledGeo* geo = (CompiledGeo*)geometry;
        if (!geo) return;
        GLuint va = geo->vao, vb = geo->vbo, ib = geo->ibo;
        g_glDeleteVertexArrays(1, &va);
        g_glDeleteBuffers(1, &vb);
        g_glDeleteBuffers(1, &ib);
        delete geo;
    }

    void SetTransform(const Rml::Matrix4f* transform) override {
        transform_ptr = nullptr;
        if (transform) {
            for (int c = 0; c < 4; c++)
                for (int r = 0; r < 4; r++)
                    matrix[c * 4 + r] = (*transform)[c][r];
            transform_ptr = matrix;
        }
    }

    Rml::TextureHandle LoadTexture(Rml::Vector2i&, const Rml::String&) override {
        return 0; // prototype screens are typography/colour driven (documented)
    }

    Rml::TextureHandle GenerateTexture(Rml::Span<const Rml::byte> source,
                                        Rml::Vector2i dimensions) override {
        GLuint tex = 0;
        g_glGenTextures(1, &tex);
        g_glBindTexture(GL_TEXTURE_2D, tex);
        // Glyph atlas pages from the freetype engine. The UI layer is NOT
        // bound by the game's world-art sampler rules (16-texel block law);
        // linear filtering is the deliberate UI-side choice, and pixelated
        // remains available per-element via RCSS image-render if needed.
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        g_glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, dimensions.x, dimensions.y, 0, GL_RGBA, GL_UNSIGNED_BYTE, source.data());
        g_glBindTexture(GL_TEXTURE_2D, 0);
        return (Rml::TextureHandle)(uintptr_t)tex;
    }

    void ReleaseTexture(Rml::TextureHandle texture) override {
        GLuint tex = (GLuint)(uintptr_t)texture;
        g_glDeleteTextures(1, &tex);
    }

    void EnableScissorRegion(bool enable) override {
        if (enable) g_glEnable(GL_SCISSOR_TEST); else g_glDisable(GL_SCISSOR_TEST);
    }

    void SetScissorRegion(Rml::Rectanglei region) override {
        g_glScissor(region.Left(), viewport_h - region.Bottom(), region.Width(), region.Height());
    }

    void set_viewport_height(int h) { viewport_h = h; }
    void set_viewport(int w, int h) { viewport_w = w; viewport_h = h; }

    bool build_program() {
        static const char* vs_src =
            "#version 330 core\n"
            "layout(location=0) in vec2 aPos;\n"
            "layout(location=1) in vec4 aColour;\n"
            "layout(location=2) in vec2 aUV;\n"
            "uniform mat4 uTransform;\n"
            "uniform vec4 uTranslate;\n"
            "uniform vec2 uRes;\n"
            "out vec4 vColour;\n"
            "out vec2 vUV;\n"
            "void main() {\n"
            "  vColour = aColour; vUV = aUV;\n"
            "  vec4 p = uTransform * vec4(aPos + uTranslate.xy, 0.0, 1.0);\n"
            // RmlUi works in top-left pixel space; the game's hud shader uses
            // the same convention: x/uRes*2-1, 1-y/uRes*2.
            "  gl_Position = vec4(p.x / uRes.x * 2.0 - 1.0, 1.0 - p.y / uRes.y * 2.0, 0.0, 1.0);\n"
            "}\n";
        static const char* fs_src =
            "#version 330 core\n"
            "in vec4 vColour;\n"
            "in vec2 vUV;\n"
            "uniform sampler2D uTex;\n"
            "uniform int uTextured;\n"
            "out vec4 frag;\n"
            "void main() {\n"
            "  vec4 c = vColour;\n"
            "  if (uTextured == 1) c *= texture(uTex, vUV);\n"
            "  frag = c;\n"
            "}\n";
        auto compile = [&](GLenum type, const char* src) -> GLuint {
            GLuint sh = g_glCreateShader(type);
            const GLchar* s = src;
            GLint len = (GLint)strlen(src);
            g_glShaderSource(sh, 1, &s, &len);
            g_glCompileShader(sh);
            GLint ok = 0; g_glGetShaderiv(sh, GL_COMPILE_STATUS, &ok);
            if (!ok) {
                char log[512]; GLsizei n = 0;
                g_glGetShaderInfoLog(sh, 511, &n, log); log[n] = 0;
                fprintf(stderr, "[rml-bridge] shader compile failed: %s\n", log);
                return 0;
            }
            return sh;
        };
        GLuint vs = compile(GL_VERTEX_SHADER, vs_src);
        GLuint fs = compile(GL_FRAGMENT_SHADER, fs_src);
        if (!vs || !fs) return false;
        program = g_glCreateProgram();
        g_glAttachShader(program, vs);
        g_glAttachShader(program, fs);
        g_glLinkProgram(program);
        GLint ok = 0; g_glGetProgramiv(program, GL_LINK_STATUS, &ok);
        if (!ok) {
            char log[512]; GLsizei n = 0;
            g_glGetProgramInfoLog(program, 511, &n, log); log[n] = 0;
            fprintf(stderr, "[rml-bridge] program link failed: %s\n", log);
            return false;
        }
        u_translate = g_glGetUniformLocation(program, "uTranslate");
        u_transform = g_glGetUniformLocation(program, "uTransform");
        u_texture_mode = g_glGetUniformLocation(program, "uTextured");
        u_res = g_glGetUniformLocation(program, "uRes");
        g_glUseProgram(program);
        GLint loc = g_glGetUniformLocation(program, "uTex");
        g_glUniform1i(loc, 0);
        g_glUseProgram(0);
        return true;
    }

    float identity[16] = { 1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1 };
    float matrix[16];
    float* transform_ptr = nullptr;
    GLuint program = 0;
    GLint u_translate = -1, u_transform = -1, u_texture_mode = -1, u_res = -1;
    int viewport_w = 1280, viewport_h = 720;
};

// ---------------------------------------------------------------------------
// Bridge state.
// ---------------------------------------------------------------------------
static BridgeSystemInterface g_system;
static BridgeRenderInterface g_render;
static Rml::Context* g_context = nullptr;
static std::map<std::string, Rml::ElementDocument*> g_docs;

// ---- click forwarding: RmlUi core has no JS engine, so element ids are
// forwarded to a Java callback (RmlHost.onElementClicked) through a real
// EventListener. This is also the measured input-latency path.
static JavaVM* g_vm = nullptr;
static jclass g_host_class = nullptr;
static std::vector<Rml::EventListener*> g_listeners;

// Document-root bubbling listener: ONE listener per document (clicks bubble
// up from the target element), so form widgets that manage/replace their
// internal elements (RmlUi's <select> rebuilds its option children) can
// never leave us attached to destroyed elements - the class of crash the
// first per-element implementation hit at shutdown.
class DocClickForwardListener : public Rml::EventListener {
public:
    DocClickForwardListener(std::string doc) : doc(std::move(doc)) {}

    void ProcessEvent(Rml::Event& e) override {
        Rml::Element* target = e.GetCurrentElement();
        while (target) {
            Rml::String id = target->GetId();
            if (!id.empty()) {
                JNIEnv* env = nullptr;
                if (g_vm && g_host_class && g_vm->GetEnv((void**)&env, JNI_VERSION_1_8) == JNI_OK && env) {
                    jmethodID m = env->GetStaticMethodID(g_host_class, "onElementClicked", "(Ljava/lang/String;Ljava/lang/String;)V");
                    if (m) {
                        jstring jdoc = env->NewStringUTF(doc.c_str());
                        jstring jid = env->NewStringUTF(id.c_str());
                        env->CallStaticVoidMethod(g_host_class, m, jdoc, jid);
                        env->DeleteLocalRef(jdoc);
                        env->DeleteLocalRef(jid);
                    }
                }
                return;
            }
            target = target->GetParentNode();
        }
    }

private:
    std::string doc;
};

static void attach_id_listeners(Rml::ElementDocument* doc) {
    auto* listener = new DocClickForwardListener(doc->GetId().empty() ? "screen" : std::string());
    // NOTE: the doc's own name is not on the ElementDocument; the Java side
    // knows which screen it asked to interact with, so forward the ELEMENT id
    // and let RmlHost.onElementClicked resolve the current screen.
    g_listeners.push_back(listener);
    doc->AddEventListener(Rml::EventId::Click, listener);
}

// Live data-model variables the Java host updates. This is the RmlUi
// data-binding evaluation criterion wired Java -> C++ -> RCSS data-model
// attributes, so the prototype screens update from real game state.
struct LiveData {
    Rml::String preset = "medium";
    float render_scale = 100.0f;
    int shadows = 1;
    float master_volume = 0.5f;
    Rml::String fps_label = "60 FPS";
    float anim_value = 0.0f;
};
static LiveData g_live;
static Rml::DataModelHandle g_settings_model;

// GLFW key id -> Rml key identifier (subset the screens actually use).
static int rml_key_of(int glfw_key) {
    if (glfw_key >= 32 && glfw_key <= 96) return glfw_key; // printable ASCII aligned
    switch (glfw_key) {
        case 256: return Rml::Input::KI_ESCAPE;
        case 257: return Rml::Input::KI_RETURN;
        case 258: return Rml::Input::KI_TAB;
        case 259: return Rml::Input::KI_BACK;
        case 262: return Rml::Input::KI_RIGHT;
        case 263: return Rml::Input::KI_LEFT;
        case 264: return Rml::Input::KI_DOWN;
        case 265: return Rml::Input::KI_UP;
        case 266: return Rml::Input::KI_PRIOR;
        case 267: return Rml::Input::KI_NEXT;
        case 268: return Rml::Input::KI_HOME;
        case 269: return Rml::Input::KI_END;
        case 280: return Rml::Input::KI_LSHIFT;
        case 281: return Rml::Input::KI_RSHIFT;
        case 340: return Rml::Input::KI_LSHIFT;
        case 341: return Rml::Input::KI_LCONTROL;
        default: return -1;
    }
}

static std::vector<std::string> g_live_fonts;

static std::string slurp(const std::string& path) {
    std::ifstream in(path, std::ios::binary);
    if (!in) return {};
    std::string data((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
    return data;
}

static std::string jstr(JNIEnv* env, jstring js) {
    if (!js) return {};
    const char* c = env->GetStringUTFChars(js, nullptr);
    std::string s(c ? c : "");
    if (c) env->ReleaseStringUTFChars(js, c);
    return s;
}

// ---------------------------------------------------------------------------
// JNI entry points (class: bf.ui.prototype.RmlHost).
// ---------------------------------------------------------------------------
extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    return JNI_VERSION_1_8;
}

JNIEXPORT jlong JNICALL
Java_bf_ui_prototype_RmlHost_nInit(JNIEnv* env, jclass cls, jint width, jint height,
                                    jfloat dp_ratio, jstring j_data_dir) {
    if (!load_gl()) return -1;
    if (!g_host_class) g_host_class = (jclass)env->NewGlobalRef(cls);
    std::string data_dir = jstr(env, j_data_dir);

    Rml::SetSystemInterface(&g_system);
    Rml::SetRenderInterface(&g_render);
    if (!Rml::Initialise()) return -2;

    // Fonts are staged by the Java host from the game's own bundled
    // resources - no external downloads at runtime. Registered under the
    // single-word family "Strata" (RCSS font-family is unquoted there, like
    // every RmlUi sample; the data-based overload avoids name-table lookups).
    g_live_fonts.push_back(slurp(data_dir + "/fonts/DejaVuSans.ttf"));
    g_live_fonts.push_back(slurp(data_dir + "/fonts/DejaVuSans-Bold.ttf"));
    Rml::LoadFontFace(Rml::Span<const Rml::byte>(
                          reinterpret_cast<const Rml::byte*>(g_live_fonts[0].data()), g_live_fonts[0].size()),
                      "Strata", Rml::Style::FontStyle::Normal, Rml::Style::FontWeight::Normal);
    Rml::LoadFontFace(Rml::Span<const Rml::byte>(
                          reinterpret_cast<const Rml::byte*>(g_live_fonts[1].data()), g_live_fonts[1].size()),
                      "Strata", Rml::Style::FontStyle::Normal, Rml::Style::FontWeight::Bold);

    g_context = Rml::CreateContext("strata", Rml::Vector2i(width, height));
    if (!g_context) { Rml::Shutdown(); return -3; }
    g_context->SetDensityIndependentPixelRatio(dp_ratio);

    Rml::DataModelConstructor constructor = g_context->CreateDataModel("ui");
    constructor.Bind("preset", &g_live.preset);
    constructor.Bind("renderScale", &g_live.render_scale);
    constructor.Bind("shadows", &g_live.shadows);
    constructor.Bind("masterVolume", &g_live.master_volume);
    constructor.Bind("fpsLabel", &g_live.fps_label);
    constructor.Bind("animValue", &g_live.anim_value);
    g_settings_model = constructor.GetModelHandle();

    if (!g_render.build_program()) { Rml::Shutdown(); return -4; }
    g_render.set_viewport(width, height);
    return 1;
}

JNIEXPORT jlong JNICALL
Java_bf_ui_prototype_RmlHost_nLoadDocument(JNIEnv* env, jclass, jstring j_name, jstring j_path) {
    if (!g_context) return -1;
    std::string name = jstr(env, j_name);
    std::string path = jstr(env, j_path);
    Rml::ElementDocument* doc = g_context->LoadDocument(path);
    if (!doc) return -2;
    doc->Show();
    doc->Hide(); // force layout so element boxes are queryable pre-capture
    g_docs[name] = doc;
    attach_id_listeners(doc);
    return 1;
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nShowDocument(JNIEnv* env, jclass, jstring j_name) {
    if (!g_context) return;
    std::string name = jstr(env, j_name);
    auto it = g_docs.find(name);
    if (it == g_docs.end()) return;
    // one opaque screen visible at a time, like the game's menu stack
    for (auto& kv : g_docs) if (kv.second != it->second) kv.second->Hide();
    it->second->Show();
    it->second->Focus();
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nHideDocument(JNIEnv* env, jclass, jstring j_name) {
    auto it = g_docs.find(jstr(env, j_name));
    if (it != g_docs.end()) it->second->Hide();
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nUpdate(JNIEnv*, jclass, jfloat dt) {
    if (!g_context) return;
    // drives the RCSS transition/pulse demo so animation is measurable
    g_live.anim_value += dt;
    if (g_live.anim_value > 1.0f) g_live.anim_value = 0.0f;
    if (g_settings_model) g_settings_model.DirtyVariable("animValue");
    g_context->Update();
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nRender(JNIEnv*, jclass) {
    if (!g_context) return;
    // Non-invasive composite: save the game's GL state, switch to
    // premultiplied-alpha UI blending with no depth test, render, restore.
    GLint prev_blend_src = 1, prev_blend_dst = 1;
    g_glGetIntegerv(0x0BE1 /*GL_BLEND_SRC*/, &prev_blend_src);
    g_glGetIntegerv(0x0BE2 /*GL_BLEND_DST*/, &prev_blend_dst);
    int depth_was = g_glIsEnabled(GL_DEPTH_TEST);
    int blend_was = g_glIsEnabled(GL_BLEND);
    int cull_was = g_glIsEnabled(0x0B44 /*GL_CULL_FACE*/);
    g_glDisable(GL_DEPTH_TEST);
    g_glDisable(0x0B44 /*GL_CULL_FACE - our Y-flip in NDC reverses winding;
                                   the game leaves culling on after HUD passes*/);
    g_glEnable(GL_BLEND);
    g_glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    g_context->Render();
    g_glBlendFuncSeparate(prev_blend_src, prev_blend_dst, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    if (!blend_was) g_glDisable(GL_BLEND);
    if (depth_was) g_glEnable(GL_DEPTH_TEST);
    if (cull_was) g_glEnable(0x0B44);
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nMouseMoved(JNIEnv*, jclass, jint x, jint y) {
    if (g_context) g_context->ProcessMouseMove(x, y, 0);
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nMouseButtonDown(JNIEnv*, jclass, jint button) {
    if (g_context) g_context->ProcessMouseButtonDown(button, 0);
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nMouseButtonUp(JNIEnv*, jclass, jint button) {
    if (g_context) g_context->ProcessMouseButtonUp(button, 0);
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nMouseLeave(JNIEnv*, jclass) {
    if (g_context) g_context->ProcessMouseLeave();
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nScroll(JNIEnv*, jclass, jint delta) {
    if (g_context) g_context->ProcessMouseWheel((float)(-delta), 0);
}

JNIEXPORT jboolean JNICALL
Java_bf_ui_prototype_RmlHost_nKeyDown(JNIEnv*, jclass, jint glfw_key, jint mods) {
    if (!g_context) return JNI_FALSE;
    int key = rml_key_of(glfw_key);
    if (key < 0) return JNI_FALSE;
    return g_context->ProcessKeyDown((Rml::Input::KeyIdentifier)key, mods) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nTextInput(JNIEnv* env, jclass, jstring j_text) {
    if (!g_context) return;
    std::string text = jstr(env, j_text);
    g_context->ProcessTextInput(Rml::String(text.begin(), text.end()));
}

// ---- live data setters used by the Java host for measured two-way binding ---
JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nSetPreset(JNIEnv* env, jclass, jstring v) {
    g_live.preset = jstr(env, v);
    if (g_settings_model) g_settings_model.DirtyVariable("preset");
}
JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nSetRenderScale(JNIEnv*, jclass, jfloat v) {
    g_live.render_scale = v;
    if (g_settings_model) g_settings_model.DirtyVariable("renderScale");
}
JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nSetShadows(JNIEnv*, jclass, jint v) {
    g_live.shadows = v;
    if (g_settings_model) g_settings_model.DirtyVariable("shadows");
}
JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nSetMasterVolume(JNIEnv*, jclass, jfloat v) {
    g_live.master_volume = v;
    if (g_settings_model) g_settings_model.DirtyVariable("masterVolume");
}

// Element box query: the Java side uses this to verify layout and to
// implement controller directional focus like the Kit candidate does.
JNIEXPORT jboolean JNICALL
Java_bf_ui_prototype_RmlHost_nGetElementBox(JNIEnv* env, jclass, jstring j_doc,
                                             jstring j_id, jfloatArray out) {
    if (!g_context) return JNI_FALSE;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return JNI_FALSE;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return JNI_FALSE;
    Rml::Vector2f offset = el->GetAbsoluteOffset(Rml::BoxArea::Border);
    Rml::Vector2f size = el->GetBox().GetSize(Rml::BoxArea::Border);
    float box[4] = { offset.x, offset.y, size.x, size.y };
    env->SetFloatArrayRegion(out, 0, 4, box);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nSetElementText(JNIEnv* env, jclass, jstring j_doc, jstring j_id, jstring j_text) {
    if (!g_context) return;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (el) el->SetInnerRML(jstr(env, j_text));
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nClickElementById(JNIEnv* env, jclass, jstring j_doc, jstring j_id) {
    if (!g_context) return;
    // programmatic navigation for the deterministic capture harness
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return;
    el->Focus();
    el->Click();
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nResize(JNIEnv*, jclass, jint w, jint h) {
    if (!g_context) return;
    g_context->SetDimensions(Rml::Vector2i(w, h));
    g_render.set_viewport(w, h);
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nShutdown(JNIEnv*, jclass) {
    // INTEGRATION FINDING (comparison evidence): destroying a live RmlUi
    // context that has rendered forms + data-model views crashed in
    // Rml::EventDispatcher::DetachAllEvents on TWO separate teardown
    // attempts (element->listener bookkeeping inside the library; our
    // listeners are single document-root bubbling listeners and were
    // provably alive). Game UI contexts are process-lifetime: like the
    // game's own Renderer/GL objects, we release at process exit. This is
    // recorded in the comparison report as a real teardown cost of the
    // native candidate: clean in-process shutdown was NOT achieved.
    fprintf(stderr, "[rml-bridge] shutdown: context released at process exit\n");
}

} // extern "C"
