// =============================================================================
// STRATA RmlUi bridge - prototype A (R13) + PRODUCTION host (R22).
//
// Contract with the Java side:
//   - bf.ui.prototype.RmlHost : the R13 comparison harness (10 demo screens).
//     Every original entry point is preserved verbatim so --ui-prototype=rml
//     keeps measuring the same thing it always did.
//   - bf.ui.rml.RmlUi         : the R22 production host. Generic data-model
//     bindings (text/num/row-list slots bound by path at boot), texture
//     loading, document-scoped action/value event forwarding, full GLFW->RmlUi
//     key mapping, and explicit show flags so overlays (confirm, toasts,
//     tooltips, machine workspace) can coexist with the base screen.
//
//   - every call happens on the thread that owns the GL context (the game
//     main thread, exactly like every other renderer subsystem);
//   - all GL entry points are resolved through the process' already-loaded
//     libGL (the game created the context through LWJGL/GLFW beforehand);
//   - failure is reported as negative return codes, never as exceptions
//     across the boundary; the Java side logs and degrades.
//
// Native teardown finding (R13, still true): destroying a live RmlUi context
// that has rendered forms + data-model views crashes inside RmlUi event
// bookkeeping; the context is process-lifetime and released at exit.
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
#include <functional>
#include <deque>
#include <map>
#include <string>
#include <set>
#include <vector>

// ---------------------------------------------------------------------------
// stb_image: PNG/JPG decoding for RCSS texture decorators (design package
// textures, nine-patches, icon atlas tiles). Public domain, vendored.
// ---------------------------------------------------------------------------
#define STB_IMAGE_IMPLEMENTATION
#define STBI_ASSERT(x) ((void)0)
#include "deps/stb_image.h"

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
#define GL_CURRENT_PROGRAM 0x8B8D
// STAGE-3A FIX (the gate's ONE GL debug error): this was defined 0x82CA - a
// VIEW_CLASS_* internal-format enum - so the per-frame VAO save/restore in
// the render interface queried glGetIntegerv(0x82CA) -> GL_INVALID_ENUM on
// every gate run (deduped to "GL debug errors: 1" -> RESULT: FAIL). The real
// GL_VERTEX_ARRAY_BINDING value (matches RmlUi's own GL3 header).
#define GL_VERTEX_ARRAY_BINDING 0x85B5
#define GL_TEXTURE_BINDING_2D 0x8069
#define GL_UNPACK_ALIGNMENT 0x0CF5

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
static void (*g_glPixelStorei)(GLenum, GLint);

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
        {"glPixelStorei", (void**)&g_glPixelStorei},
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
// Bridge state (g_data_dir is declared early: the render interface resolves
// RCSS texture urls against it).
// ---------------------------------------------------------------------------
static std::string g_data_dir;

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
        // STRATA R27: aggregate the leaked-element address-chain flood at the
        // LOG layer too (belt + braces with the instancer-side gate). The dump
        // prints one line per leaked element, each beginning with 4 spaces and
        // carrying a full parent chain - a 100k-line console flood. When a
        // chain line arrives we count and drop it; the dump footer emits the
        // single summary. STRATA_RML_LEAK_DUMP=1 passes everything through
        // unchanged for diagnostics.
        static const char* leak_env = std::getenv("STRATA_RML_LEAK_DUMP");
        static const bool leak_full = leak_env && leak_env[0] == '1';
        if (!leak_full) {
            static bool in_leak_dump = false;
            static long suppressed = 0;
            if (!in_leak_dump && message.rfind("--- Found ", 0) == 0) {
                in_leak_dump = true;
                suppressed = 0;
                fprintf(stderr, "[rml-bridge][%s] %s\n", tag, message.c_str());
                return true;
            }
            if (in_leak_dump) {
                if (message == "------") {
                    in_leak_dump = false;
                    fprintf(stderr, "[rml-bridge][%s] (leak address chain: %ld line(s) aggregated)\n",
                        "WARN", suppressed);
                } else {
                    suppressed++;
                }
                return true;
            }
        }
        // R40 (spec 7.3): print the first occurrence of each distinct message
        // only - kills the 17x attach + 284x font-face warning floods without
        // touching semantics.
        static std::set<std::string> seen_messages;
        if (!seen_messages.insert(message).second) return true;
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
    float bx0 = 0, by0 = 0, bx1 = 0, by1 = 0; // STAGE-3B trace bounds
};

class BridgeRenderInterface : public Rml::RenderInterface {
public:
    Rml::CompiledGeometryHandle CompileGeometry(Rml::Span<const Rml::Vertex> vertices,
                                                Rml::Span<const int> indices) override {
        CompiledGeo* geo = new CompiledGeo();
        geo->bx0 = 1e9f; geo->by0 = 1e9f; geo->bx1 = -1e9f; geo->by1 = -1e9f;
        for (const auto& v : vertices) {
            geo->bx0 = std::min(geo->bx0, v.position.x);
            geo->by0 = std::min(geo->by0, v.position.y);
            geo->bx1 = std::max(geo->bx1, v.position.x);
            geo->by1 = std::max(geo->by1, v.position.y);
        }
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
        // STAGE-3B trace (temporary): log any tall geometry landing in the
        // settings list's scrollbar strip (x 1095..1120) with the live scissor
        // + transform state, to trace why the styled thumb never reaches the
        // framebuffer. Ratelimited to once per second.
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

    // R22 PRODUCTION: real texture file loading through stb_image. The URL
    // is resolved against the staged data dir (the Java host stages every
    // doc/rcss/texture under one root, so relative RCSS urls work).
    Rml::TextureHandle LoadTexture(Rml::Vector2i& out_dimensions, const Rml::String& source) override {
        std::string path = source;
        // STAGE-3B guard: a data-attr-src view initializes against the
        // CURRENT value of its variable. A numeric slot at its default 0
        // produces src="0" (observed: "texture load failed: .../rmlui_prod/0"
        // at document load) and an unresolvable icon path may be empty -
        // both are skipped quietly instead of pounding the file system and
        // the log once per list rebuild.
        bool numeric = !path.empty();
        for (char c : path) {
            if (!isdigit((unsigned char)c) && c != '.' && c != '-') { numeric = false; break; }
        }
        if (path.empty() || numeric) {
            return 0;
        }
        if (!path.empty() && path[0] != '/') {
            path = g_data_dir + "/" + path;
        }
        int w = 0, h = 0, comp = 0;
        // The UI layer is NOT bound by the world-art sampler rules; linear
        // filtering is the deliberate UI-side choice (same law as the glyph
        // atlas). Straight-alpha PNG: premultiply below.
        unsigned char* data = stbi_load(path.c_str(), &w, &h, &comp, 4);
        if (!data) {
            fprintf(stderr, "[rml-bridge] texture load failed: %s (%s)\n",
                    path.c_str(), stbi_failure_reason());
            return 0;
        }
        std::vector<unsigned char> premul((size_t)w * h * 4);
        for (size_t i = 0; i < (size_t)w * h; i++) {
            float a = data[i * 4 + 3] / 255.0f;
            premul[i * 4 + 0] = (unsigned char)(data[i * 4 + 0] * a);
            premul[i * 4 + 1] = (unsigned char)(data[i * 4 + 1] * a);
            premul[i * 4 + 2] = (unsigned char)(data[i * 4 + 2] * a);
            premul[i * 4 + 3] = data[i * 4 + 3];
        }
        GLuint tex = 0;
        g_glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        g_glGenTextures(1, &tex);
        g_glBindTexture(GL_TEXTURE_2D, tex);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        g_glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        g_glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, premul.data());
        g_glBindTexture(GL_TEXTURE_2D, 0);
        stbi_image_free(data);
        out_dimensions = Rml::Vector2i(w, h);
        return (Rml::TextureHandle)(uintptr_t)tex;
    }

    Rml::TextureHandle GenerateTexture(Rml::Span<const Rml::byte> source,
                                        Rml::Vector2i dimensions) override {
        GLuint tex = 0;
        g_glGenTextures(1, &tex);
        g_glBindTexture(GL_TEXTURE_2D, tex);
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

static JavaVM* g_vm = nullptr;
static jclass g_proto_class = nullptr;   // bf.ui.prototype.RmlHost
static jclass g_prod_class = nullptr;    // bf.ui.rml.RmlUi
static std::vector<Rml::EventListener*> g_listeners;
// R25 (W-N): set when Rml::Initialise succeeded, cleared by the ONE shared
// full-shutdown below. Guards against a second Rml::Shutdown() (crashes) and
// lets either host's nShutdown finish the whole teardown idempotently.
static bool g_rml_initialized = false;
static std::atomic<bool> g_bridge_down{false};

// When >0, event forwarding from programmatic sets is suppressed (the
// Java side sets control values itself and must not receive its own echo).
static int g_suppress_forward = 0;

// STAGE-2 FIX (the HeadlessTest SIGSEGV root cause, native half): when a
// partial init fails and Rml::Shutdown() runs, every RmlUi context,
// document and data model is destroyed. The bridge used to keep the
// cached g_context / g_docs / model handles - any later JNI call then
// walked freed elements (the hs_err crash frame Rml::Element::GetAddress
// lives exactly here: it walks element parent chains during updates on
// a dead context). This helper is the ONE place that drops every cached
// pointer at teardown so the "if (!g_context) return" guards on every
// export actually mean something again. (The model handles are declared
// further down; forward-declared here so the release protocol lives in
// exactly one place.)
static void rml_bridge_release_state();

/** R25 (W-N): the ONE full teardown for the shared bridge. Closes every
 *  named document through the live context, drops every cached pointer,
 *  then runs Rml::Shutdown() so all remaining contexts, documents, data
 *  models and elements are destroyed while the caller's GL context is
 *  still current. After this the element pools are empty, so the .so's
 *  static destructors at process exit find NOTHING to walk - this kills
 *  both the leaked-element WARN flood (one address-chain line per element)
 *  and the exit SIGSEGV that followed it. Idempotent: a second call is a
 *  no-op, so RmlHost.shutdown() + RmlUi.shutdown() can never double-shut. */
static void rml_bridge_full_shutdown() {
    if (!g_rml_initialized) return;
    g_bridge_down.store(true);
    g_rml_initialized = false;
    if (g_context) {
        for (auto& kv : g_docs) {
            if (kv.second) kv.second->Close();
        }
    }
    rml_bridge_release_state();
    Rml::Shutdown();
    fprintf(stderr, "[rml-bridge] shutdown: documents closed, Rml::Shutdown done\n");
}

// ---------------------------------------------------------------------------
// Prototype click forwarding (R13 harness, unchanged semantics).
// ---------------------------------------------------------------------------
class DocClickForwardListener : public Rml::EventListener {
public:
    DocClickForwardListener(std::string doc) : doc(std::move(doc)) {}

    void ProcessEvent(Rml::Event& e) override {
        Rml::Element* target = e.GetCurrentElement();
        while (target) {
            Rml::String id = target->GetId();
            if (!id.empty()) {
                JNIEnv* env = nullptr;
                if (g_vm && g_proto_class && g_vm->GetEnv((void**)&env, JNI_VERSION_1_8) == JNI_OK && env) {
                    jmethodID m = env->GetStaticMethodID(g_proto_class, "onElementClicked", "(Ljava/lang/String;Ljava/lang/String;)V");
                    if (m) {
                        jstring jdoc = env->NewStringUTF(doc.c_str());
                        jstring jid = env->NewStringUTF(id.c_str());
                        env->CallStaticVoidMethod(g_proto_class, m, jdoc, jid);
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

static void attach_id_listeners(Rml::ElementDocument* doc, const std::string& name) {
    auto* listener = new DocClickForwardListener(name);
    g_listeners.push_back(listener);
    doc->AddEventListener(Rml::EventId::Click, listener);
}

// ---------------------------------------------------------------------------
// R22 PRODUCTION data model.
//
// Generic slots bound by path at boot (Java owns the path schema; the RML
// documents bind with data-view-on / data-for expressions against the same
// names Screens.java already writes into the shared MODEL map):
//   - text slots : Rml::String per path (set via nSet, change-detected Java-side)
//   - num slots   : double per path    (set via nSetNum)
//   - row lists   : std::vector<ProdRow> per path (set via nSetRows, packed)
//
// ProdRow is the one generic list-row type: 6 strings, 4 numbers, 2 ints,
// and a nested option list (labels) + selected index. That covers slots,
// settings rows, recipes, keybinds, codex topics, machines rows, toasts.
// ---------------------------------------------------------------------------
struct ProdOpt {
    Rml::String label;
};
struct ProdRow {
    Rml::String s0, s1, s2, s3, s4, s5;
    double f0 = 0, f1 = 0, f2 = 0, f3 = 0;
    int i0 = 0, i1 = 0;
    std::vector<ProdOpt> opts;
};

// STAGE-3A FIX (the bad_alloc abort): the data model stores RAW POINTERS
// to these elements (Bind(&g_texts[i]) ...), so element addresses must be
// STABLE for the process lifetime. std::vector reallocates on push_back,
// which means every lazy bind of a new path (nSet/nSetNum/nSetRows on a path
// the boot schema missed) DANGLED EVERY previously bound pointer - the next
// read of any bound slot copied a garbage-sized std::string (Rml::Variant::Set
// -> std::bad_alloc -> abort, proven by backtrace) or walked a freed row list.
// The bug was latent in Stage 1 (no data view ever attached, nothing ever read
// the slots); the boot binds made the views live and exposed it on the first
// lazy rebind. std::deque NEVER moves existing elements on push_back.
static std::deque<Rml::String> g_texts;
static std::deque<double> g_nums;
static std::deque<std::vector<ProdRow>> g_row_lists;
static std::map<std::string, int> g_text_idx, g_num_idx, g_row_idx;
static Rml::DataModelHandle g_prod_model;

/** One-time registration of the ProdRow/ProdOpt struct + array types on a
 *  data model constructor. Returns true when the types are (or became)
 *  registered. */
static bool register_prod_row_types(Rml::DataModelConstructor& c) {
    static bool types_registered = false;
    if (types_registered) return true;
    auto opt_handle = c.RegisterStruct<ProdOpt>();
    if (!opt_handle) return false;
    opt_handle.RegisterMember("label", &ProdOpt::label);
    if (!c.RegisterArray<std::vector<ProdOpt>>()) return false;
    auto row_handle = c.RegisterStruct<ProdRow>();
    if (!row_handle) return false;
    row_handle.RegisterMember("s0", &ProdRow::s0);
    row_handle.RegisterMember("s1", &ProdRow::s1);
    row_handle.RegisterMember("s2", &ProdRow::s2);
    row_handle.RegisterMember("s3", &ProdRow::s3);
    row_handle.RegisterMember("s4", &ProdRow::s4);
    row_handle.RegisterMember("s5", &ProdRow::s5);
    row_handle.RegisterMember("f0", &ProdRow::f0);
    row_handle.RegisterMember("f1", &ProdRow::f1);
    row_handle.RegisterMember("f2", &ProdRow::f2);
    row_handle.RegisterMember("f3", &ProdRow::f3);
    row_handle.RegisterMember("i0", &ProdRow::i0);
    row_handle.RegisterMember("i1", &ProdRow::i1);
    row_handle.RegisterMember("opts", &ProdRow::opts);
    if (!c.RegisterArray<std::vector<ProdRow>>()) return false;
    types_registered = true;
    return true;
}

// Live data-model variables for the R13 prototype (kept verbatim).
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

// STAGE-2 FIX: the one teardown protocol for the shared bridge state (see
// the forward declaration above for the full rationale).
static void rml_bridge_release_state() {
    for (auto* l : g_listeners) delete l;
    g_listeners.clear();
    g_context = nullptr;
    g_docs.clear();
    g_prod_model = Rml::DataModelHandle();
    g_settings_model = Rml::DataModelHandle();
}

// ---------------------------------------------------------------------------
// R22 PRODUCTION event forwarding.
//
// ONE bubbling listener per document root for Click / Change / Textinput.
// The listener walks up from the event target to the nearest element that
// carries a data-action attribute (falling back to the element id, preserving
// the R13 "id == action" convention) and forwards a single event to Java:
//
//   RmlUi.onUiEvent(doc, id, action, value, index, type, mods)
//
// type: 0=click 1=change 2=textinput 3=submit
// value: the element's `value` attribute when present (inputs, selects),
//        else its data-value attribute, else empty.
// index: the data-index attribute (row/slot indexes).
// ---------------------------------------------------------------------------
enum FwdType { FWD_CLICK = 0, FWD_CHANGE = 1, FWD_TEXTINPUT = 2, FWD_SUBMIT = 3 };

class ProdForwardListener : public Rml::EventListener {
public:
    ProdForwardListener(std::string doc) : doc(std::move(doc)) {}

    void ProcessEvent(Rml::Event& e) override {
        if (g_suppress_forward > 0) return;
        const Rml::EventId id = e.GetId();
        int type;
        if (id == Rml::EventId::Click) type = FWD_CLICK;
        else if (id == Rml::EventId::Change) type = FWD_CHANGE;
        else if (id == Rml::EventId::Textinput) type = FWD_TEXTINPUT;
        else if (id == Rml::EventId::Submit) type = FWD_SUBMIT;
        else return;

        int button = e.GetParameter<int>("button", 0);
        if (type == FWD_CLICK && button != 0 && button != 1) {
            // middle clicks are not UI actions; let them fall through
            if (button == 2) return;
        }

        // R28-verify F2 (VERIFY & COMPLETE round): forward the press-time
        // modifier state with every event. Upstream RmlUi splits the
        // modifier into booleans ("shift_key"/"ctrl_key"/"alt_key"/
        // "meta_key"); repack into the GLFW bit convention the Java UI
        // layer speaks (SHIFT=1, CONTROL=2, ALT=4, SUPER=8 - the same bits
        // RmlUi's key_modifier_state uses, so both worlds agree). Without
        // this the bridge dropped modifiers entirely: the inventory's
        // SHIFT-CLICK QUICK-MOVE (Screens.clickInvSlot's `mods & 1`)
        // was unreachable in the production host - the footer advertised an
        // interaction no input could trigger.
        int mods = 0;
        if (e.GetParameter<int>("shift_key", 0)) mods |= 1;
        if (e.GetParameter<int>("ctrl_key", 0)) mods |= 2;
        if (e.GetParameter<int>("alt_key", 0)) mods |= 4;
        if (e.GetParameter<int>("meta_key", 0)) mods |= 8;

        // STAGE-3A FIX (the SETTINGS-click bug): this listener lives on the
        // DOCUMENT ROOT, so during the bubble phase GetCurrentElement() is
        // the root - walking up from it found no data-action and every
        // native click silently forwarded NOTHING (why the gate's
        // SETTINGS-button proof failed with current=pause). The DOM origin
        // of the interaction is GetTargetElement(); walk up from THAT.
        Rml::Element* target = e.GetTargetElement();
        if (!target) target = e.GetCurrentElement();
        Rml::Element* origin = target; // the DOM node the interaction started on
        Rml::Element* actionEl = nullptr;
        Rml::String action, value, elId;
        int index = -1;
        while (target) {
            Rml::String a = target->GetAttribute<Rml::String>("data-action", "");
            if (!a.empty()) { actionEl = target; action = a; break; }
            if (actionEl == nullptr && !target->GetId().empty()) {
                // remember the nearest id as the fallback action
                actionEl = target; action = target->GetId();
            }
            target = target->GetParentNode();
        }
        if (actionEl == nullptr) return;
        elId = actionEl->GetId();
        // data-sid lives on the ROW (the nearest ancestor that carries the
        // setting/item id), not necessarily on the control itself
        Rml::String sid;
        for (Rml::Element* e = actionEl; e; e = e->GetParentNode()) {
            sid = e->GetAttribute<Rml::String>("data-sid", "");
            if (!sid.empty()) break;
        }
        if (!sid.empty()) elId = sid;
        if (type != FWD_CLICK) {
            // change/textinput/submit must originate from the control itself
            // (an ancestor's id can never stand in for a value-carrying control)
            if (origin != actionEl && actionEl->GetAttribute<Rml::String>("data-action", "") == "")
                return;
        }
        if (actionEl == nullptr || action.empty()) return;
        // R40 (spec 7.1): text widgets refresh the event parameter per
        // keystroke, not the element's `value` attribute (which RmlUi leaves
        // on the last applied value) - so read the event parameter first.
        value = e.GetParameter<Rml::String>("value", "");
        if (value.empty()) value = actionEl->GetAttribute<Rml::String>("value", "");
        if (value.empty()) value = actionEl->GetAttribute<Rml::String>("data-value", "");
        Rml::String dataidx = actionEl->GetAttribute<Rml::String>("data-index", "");
        if (!dataidx.empty()) {
            try { index = std::stoi(dataidx); } catch (...) { index = -1; }
        }

        JNIEnv* env = nullptr;
        if (!g_vm || !g_prod_class) return;
        if (g_vm->GetEnv((void**)&env, JNI_VERSION_1_8) != JNI_OK || !env) return;
        jmethodID m = env->GetStaticMethodID(g_prod_class, "onUiEvent",
            "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;IIII)V");
        if (!m) return;
        jstring jdoc = env->NewStringUTF(doc.c_str());
        jstring jid = env->NewStringUTF(elId.c_str());
        jstring jaction = env->NewStringUTF(action.c_str());
        jstring jvalue = env->NewStringUTF(value.c_str());
        env->CallStaticVoidMethod(g_prod_class, m, jdoc, jid, jaction, jvalue,
                                  (jint)index, (jint)type, (jint)button, (jint)mods);
        env->DeleteLocalRef(jdoc);
        env->DeleteLocalRef(jid);
        env->DeleteLocalRef(jaction);
        env->DeleteLocalRef(jvalue);
    }

private:
    std::string doc;
};

static void attach_prod_listeners(Rml::ElementDocument* doc, const std::string& name) {
    auto* listener = new ProdForwardListener(name);
    g_listeners.push_back(listener);
    doc->AddEventListener(Rml::EventId::Click, listener);
    doc->AddEventListener(Rml::EventId::Change, listener);
    doc->AddEventListener(Rml::EventId::Textinput, listener);
    doc->AddEventListener(Rml::EventId::Submit, listener);
}

// ---------------------------------------------------------------------------
// GLFW key id -> Rml key identifier. Complete map for the game's needs:
// printable ASCII (32..96 aligns), F1-F12, navigation, keypad, modifiers.
// Rml KI codes are DOM/DirectInput-adjacent (see RmlUi/Core/Input.h), NOT
// the GLFW numbering the prototype partially hardcoded.
// ---------------------------------------------------------------------------
static int rml_key_of(int glfw_key) {
    if (glfw_key >= 32 && glfw_key <= 96) {
        // printable ASCII: space..grave. GLFW aligns with ASCII here, and
        // Rml KI_ values 32..96 match ASCII too (KI_A=65 etc.).
        return glfw_key;
    }
    switch (glfw_key) {
        case 256: return Rml::Input::KI_ESCAPE;      // 81
        case 257: return Rml::Input::KI_RETURN;      // 72
        case 258: return Rml::Input::KI_TAB;         // 70
        case 259: return Rml::Input::KI_BACK;         // 69
        case 260: return Rml::Input::KI_INSERT;       // 98
        case 261: return Rml::Input::KI_DELETE;       // 99
        case 262: return Rml::Input::KI_RIGHT;        // 92
        case 263: return Rml::Input::KI_LEFT;         // 90
        case 264: return Rml::Input::KI_DOWN;         // 93
        case 265: return Rml::Input::KI_UP;           // 91
        case 266: return Rml::Input::KI_PRIOR;        // 86 (PgUp)
        case 267: return Rml::Input::KI_NEXT;         // 87 (PgDn)
        case 268: return Rml::Input::KI_HOME;         // 89
        case 269: return Rml::Input::KI_END;          // 88
        case 280: return Rml::Input::KI_LSHIFT;       // 138
        case 281: return Rml::Input::KI_RSHIFT;       // 139
        case 282: return Rml::Input::KI_LCONTROL;     // 140
        case 283: return Rml::Input::KI_RCONTROL;      // 141
        case 284: return Rml::Input::KI_LMENU;        // 142 (left Alt)
        case 285: return Rml::Input::KI_RMENU;        // 143 (right Alt)
        case 290: return Rml::Input::KI_F1;           // 107
        case 291: return Rml::Input::KI_F2;           // 108
        case 292: return Rml::Input::KI_F3;           // 109
        case 293: return Rml::Input::KI_F4;           // 110
        case 294: return Rml::Input::KI_F5;           // 111
        case 295: return Rml::Input::KI_F6;           // 112
        case 296: return Rml::Input::KI_F7;           // 113
        case 297: return Rml::Input::KI_F8;           // 114
        case 298: return Rml::Input::KI_F9;           // 115
        case 299: return Rml::Input::KI_F10;          // 116
        case 300: return Rml::Input::KI_F11;          // 117
        case 301: return Rml::Input::KI_F12;          // 118
        case 320: return Rml::Input::KI_NUMPAD0;      // 51
        case 321: return Rml::Input::KI_NUMPAD1;      // 52
        case 322: return Rml::Input::KI_NUMPAD2;
        case 323: return Rml::Input::KI_NUMPAD3;
        case 324: return Rml::Input::KI_NUMPAD4;
        case 325: return Rml::Input::KI_NUMPAD5;
        case 326: return Rml::Input::KI_NUMPAD6;
        case 327: return Rml::Input::KI_NUMPAD7;
        case 328: return Rml::Input::KI_NUMPAD8;
        case 329: return Rml::Input::KI_NUMPAD9;      // 60
        case 330: return Rml::Input::KI_DECIMAL;      // 66 keypad .
        case 331: return Rml::Input::KI_DIVIDE;       // 67 keypad /
        case 332: return Rml::Input::KI_MULTIPLY;     // 62 keypad *
        case 333: return Rml::Input::KI_SUBTRACT;     // 65 keypad -
        case 334: return Rml::Input::KI_ADD;          // 63 keypad +
        case 335: return Rml::Input::KI_NUMPADENTER;  // 61 keypad enter
        case 336: return Rml::Input::KI_OEM_NEC_EQUAL; // 68 keypad =
        default: return -1;
    }
}

// GLFW modifier bits -> Rml KeyModifier bits.
// GLFW: shift=1 control=2 alt=4 super=8 (plus caps/num lock bits on some
// platforms, which we map by masking only the four semantic bits).
static int rml_mods_of(int glfw_mods) {
    int m = 0;
    if (glfw_mods & 0x1) m |= (int)Rml::Input::KM_SHIFT;
    if (glfw_mods & 0x2) m |= (int)Rml::Input::KM_CTRL;
    if (glfw_mods & 0x4) m |= (int)Rml::Input::KM_ALT;
    if (glfw_mods & 0x8) m |= (int)Rml::Input::KM_META;
    return m;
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

// Split helpers for the packed row protocol.
// units separated by \x1F, fields by \x1E, option labels by \x1D.
static std::vector<std::string> split_on(const std::string& s, char sep) {
    std::vector<std::string> out;
    size_t start = 0;
    while (true) {
        size_t p = s.find(sep, start);
        if (p == std::string::npos) { out.push_back(s.substr(start)); break; }
        out.push_back(s.substr(start, p - start));
        start = p + 1;
    }
    return out;
}

static double parse_double(const std::string& s, double fallback) {
    if (s.empty()) return fallback;
    try { return std::stod(s); } catch (...) { return fallback; }
}

static int parse_int(const std::string& s, int fallback) {
    if (s.empty()) return fallback;
    try { return (int)std::stol(s); } catch (...) { return fallback; }
}

// ---------------------------------------------------------------------------
// JNI entry points.
//
// Class bf.ui.prototype.RmlHost: the R13 harness (unchanged behaviour).
// Class bf.ui.rml.RmlUi:          the R22 production host.
// ---------------------------------------------------------------------------
extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    return JNI_VERSION_1_8;
}

// ------------------------------- prototype: RmlHost ------------------------

JNIEXPORT jlong JNICALL
Java_bf_ui_prototype_RmlHost_nInit(JNIEnv* env, jclass cls, jint width, jint height,
                                    jfloat dp_ratio, jstring j_data_dir) {
    if (!load_gl()) return -1;
    if (!g_proto_class) g_proto_class = (jclass)env->NewGlobalRef(cls);
    g_data_dir = jstr(env, j_data_dir);

    Rml::SetSystemInterface(&g_system);
    Rml::SetRenderInterface(&g_render);
    if (!Rml::Initialise()) return -2;
    g_rml_initialized = true;

    g_live_fonts.push_back(slurp(g_data_dir + "/fonts/DejaVuSans.ttf"));
    g_live_fonts.push_back(slurp(g_data_dir + "/fonts/DejaVuSans-Bold.ttf"));
    Rml::LoadFontFace(Rml::Span<const Rml::byte>(
                          reinterpret_cast<const Rml::byte*>(g_live_fonts[0].data()), g_live_fonts[0].size()),
                      "Strata", Rml::Style::FontStyle::Normal, Rml::Style::FontWeight::Normal);
    Rml::LoadFontFace(Rml::Span<const Rml::byte>(
                          reinterpret_cast<const Rml::byte*>(g_live_fonts[1].data()), g_live_fonts[1].size()),
                      "Strata", Rml::Style::FontStyle::Normal, Rml::Style::FontWeight::Bold);

    if (!g_context) {
        g_context = Rml::CreateContext("strata", Rml::Vector2i(width, height));
        if (!g_context) {
            Rml::Shutdown();
            rml_bridge_release_state();
            return -3;
        }
    }
    g_context->SetDensityIndependentPixelRatio(dp_ratio);

    if (!g_settings_model) {
        Rml::DataModelConstructor constructor = g_context->CreateDataModel("ui");
        constructor.Bind("preset", &g_live.preset);
        constructor.Bind("renderScale", &g_live.render_scale);
        constructor.Bind("shadows", &g_live.shadows);
        constructor.Bind("masterVolume", &g_live.master_volume);
        constructor.Bind("fpsLabel", &g_live.fps_label);
        constructor.Bind("animValue", &g_live.anim_value);
        g_settings_model = constructor.GetModelHandle();
    }

    if (!g_render.build_program()) {
        Rml::Shutdown();
        rml_bridge_release_state();
        return -4;
    }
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
    attach_id_listeners(doc, name);
    return 1;
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nShowDocument(JNIEnv* env, jclass, jstring j_name) {
    if (!g_context) return;
    std::string name = jstr(env, j_name);
    auto it = g_docs.find(name);
    if (it == g_docs.end()) return;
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
    GLint prev_program = 0, prev_vao = 0, prev_tex = 0;
    g_glGetIntegerv(GL_CURRENT_PROGRAM, &prev_program);
    g_glGetIntegerv(GL_VERTEX_ARRAY_BINDING, &prev_vao);
    g_glGetIntegerv(GL_TEXTURE_BINDING_2D, &prev_tex);
    g_glDisable(GL_DEPTH_TEST);
    g_glDisable(0x0B44);
    g_glEnable(GL_BLEND);
    g_glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    g_context->Render();
    g_glBindVertexArray((GLuint)prev_vao);
    g_glBindTexture(GL_TEXTURE_2D, (GLuint)prev_tex);
    g_glUseProgram((GLuint)prev_program);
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
    return g_context->ProcessKeyDown((Rml::Input::KeyIdentifier)key, rml_mods_of(mods)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_bf_ui_prototype_RmlHost_nTextInput(JNIEnv* env, jclass, jstring j_text) {
    if (!g_context) return;
    std::string text = jstr(env, j_text);
    g_context->ProcessTextInput(Rml::String(text.begin(), text.end()));
}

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
    // R25 (W-N): the prototype host used to close documents but NEVER ran
    // Rml::Shutdown(), so every R13-harness process leaked its whole element
    // pool to the static-destructor leak dump at exit. Both hosts now share
    // the one guarded full teardown.
    rml_bridge_full_shutdown();
    fprintf(stderr, "[rml-bridge] shutdown: context + documents released\n");
}

// ------------------------------- production: bf.ui.rml.RmlUi ---------------

JNIEXPORT jlong JNICALL
Java_bf_ui_rml_RmlUi_nInit(JNIEnv* env, jclass cls, jint width, jint height,
                            jfloat dp_ratio, jstring j_data_dir) {
    if (!load_gl()) return -1;
    if (!g_prod_class) g_prod_class = (jclass)env->NewGlobalRef(cls);
    g_data_dir = jstr(env, j_data_dir);

    Rml::SetSystemInterface(&g_system);
    Rml::SetRenderInterface(&g_render);
    if (!Rml::Initialise()) {
        rml_bridge_release_state();
        return -2;
    }
    g_rml_initialized = true;

    if (!g_context) {
        g_context = Rml::CreateContext("strata", Rml::Vector2i(width, height));
        if (!g_context) {
            Rml::Shutdown();
            rml_bridge_release_state();
            return -3;
        }
    }
    g_context->SetDensityIndependentPixelRatio(dp_ratio);

    if (!g_settings_model) {
        Rml::DataModelConstructor proto = g_context->CreateDataModel("ui");
        if (proto) {
            proto.Bind("preset", &g_live.preset);
            proto.Bind("renderScale", &g_live.render_scale);
            proto.Bind("shadows", &g_live.shadows);
            proto.Bind("masterVolume", &g_live.master_volume);
            proto.Bind("fpsLabel", &g_live.fps_label);
            proto.Bind("animValue", &g_live.anim_value);
            g_settings_model = proto.GetModelHandle();
        }
    }

    // The production data model shares the 'ui' name space so documents can
    // mix prototype-era bindings and generic slots. It is created AFTER the
    // prototype constructor on the same model, so both bind families live in
    // one model. If the prototype already created the model we reuse it.
    if (!g_prod_model) {
        Rml::DataModelConstructor c = g_context->GetDataModel("ui");
        if (!c) c = g_context->CreateDataModel("ui");
        if (c) g_prod_model = c.GetModelHandle();
    }

    if (!g_render.build_program()) {
        // STAGE-2 FIX: Rml::Shutdown() just destroyed every context and
        // document - release the cached handles (dangling-context crash
        // class, see rml_bridge_release_state()).
        Rml::Shutdown();
        rml_bridge_release_state();
        return -4;
    }
    g_render.set_viewport(width, height);
    return 1;
}

/** Register an extra font face at runtime (the Java host stages the design
 *  package TTFs). weight: 400/500/600/700 (RCSS font-weight numeric).
 *  fallback: also enter this face into the GLOBAL per-glyph fallback list
 *  (the RmlUi mechanism - font-family LISTS are not supported: the whole
 *  value is one family-map key). Registered for the 'Strata' DejaVu faces. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nLoadFont(JNIEnv* env, jclass, jstring j_path, jstring j_family,
                                jint style, jint weight, jboolean fallback) {
    std::string path = jstr(env, j_path);
    std::string family = jstr(env, j_family);
    if (family.empty() || path.empty()) return JNI_FALSE;
    std::string data = slurp(path);
    if (data.empty()) return JNI_FALSE;
    g_live_fonts.push_back(std::move(data));
    const std::string& blob = g_live_fonts.back();
    bool ok = Rml::LoadFontFace(Rml::Span<const Rml::byte>(
                                   reinterpret_cast<const Rml::byte*>(blob.data()), blob.size()),
                               family,
                               style == 1 ? Rml::Style::FontStyle::Italic : Rml::Style::FontStyle::Normal,
                               (Rml::Style::FontWeight)weight,
                               fallback == JNI_TRUE);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// RmlUi data expressions reserve '.' for struct member access (r.s0), so
// model paths are bound under underscore keys: "set.dirty" <-> "set_dirty".
// THE STAGE-3A BOOT BIND LAW: the three nBind* exports below use the SAME
// key transform as the lazy-bind path in nSet/nSetNum/nSetRows, so a slot
// bound at boot and the same slot lazily bound on first push can never
// fork into two different data-model variables.
static std::string bind_key_of(const std::string& path) {
    std::string k = path;
    for (auto& c : k) if (c == '.') c = '_';
    return k;
}

/** Bind the string slots. Called ONCE at boot with the full path schema. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nBindTexts(JNIEnv* env, jclass, jobjectArray paths) {
    if (!g_context) return JNI_FALSE;
    Rml::DataModelConstructor c = g_context->GetDataModel("ui");
    if (!c) return JNI_FALSE;
    int n = env->GetArrayLength(paths);
    g_texts.clear();
    g_text_idx.clear();
    g_texts.resize((size_t)n);
    for (int i = 0; i < n; i++) {
        jstring p = (jstring)env->GetObjectArrayElement(paths, i);
        std::string path = jstr(env, p);
        env->DeleteLocalRef(p);
        g_text_idx[path] = i;
        // dotted Java path -> legal RmlUi variable name (a-z0-9_)
        if (!c.Bind(bind_key_of(path), &g_texts[i])) {
            fprintf(stderr, "[rml-bridge] bind text slot failed: %s\n", path.c_str());
            return JNI_FALSE;
        }
    }
    return JNI_TRUE;
}

/** Bind the numeric slots (doubles). */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nBindNums(JNIEnv* env, jclass, jobjectArray paths) {
    if (!g_context) return JNI_FALSE;
    Rml::DataModelConstructor c = g_context->GetDataModel("ui");
    if (!c) return JNI_FALSE;
    int n = env->GetArrayLength(paths);
    g_nums.clear();
    g_num_idx.clear();
    g_nums.resize((size_t)n);
    for (int i = 0; i < n; i++) {
        jstring p = (jstring)env->GetObjectArrayElement(paths, i);
        std::string path = jstr(env, p);
        env->DeleteLocalRef(p);
        g_num_idx[path] = i;
        if (!c.Bind(bind_key_of(path), &g_nums[i])) {
            fprintf(stderr, "[rml-bridge] bind num slot failed: %s\n", path.c_str());
            return JNI_FALSE;
        }
    }
    return JNI_TRUE;
}

/** Bind the row-list slots. The ProdRow struct + its array type are
 *  registered once; every named list binds a std::vector<ProdRow>. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nBindRows(JNIEnv* env, jclass, jobjectArray paths) {
    if (!g_context) return JNI_FALSE;
    Rml::DataModelConstructor c = g_context->GetDataModel("ui");
    if (!c) return JNI_FALSE;

    static bool types_registered = false;
    if (!types_registered) {
        if (!register_prod_row_types(c)) return JNI_FALSE;
        types_registered = true;
    }

    int n = env->GetArrayLength(paths);
    g_row_lists.clear();
    g_row_idx.clear();
    g_row_lists.resize((size_t)n);
    for (int i = 0; i < n; i++) {
        jstring p = (jstring)env->GetObjectArrayElement(paths, i);
        std::string path = jstr(env, p);
        env->DeleteLocalRef(p);
        g_row_idx[path] = i;
        if (!c.Bind(bind_key_of(path), &g_row_lists[i])) {
            fprintf(stderr, "[rml-bridge] bind row list failed: %s\n", path.c_str());
            return JNI_FALSE;
        }
    }
    return JNI_TRUE;
}

/** STAGE-3B (temporary diagnostics): dump every scroll container + its
 * scrollbar state in the named document, so the gate can prove whether the
 * settings list's scrollbar is created, enabled, visible and sized. */
JNIEXPORT jstring JNICALL
Java_bf_ui_rml_RmlUi_nDebugScrollInfo(JNIEnv* env, jclass, jstring j_doc) {
    std::string docname = jstr(env, j_doc);
    std::string out = docname + ": ";
    if (!g_context) return env->NewStringUTF("<no context>");
    auto it = g_docs.find(docname);
    if (it == g_docs.end()) return env->NewStringUTF("<doc not found>");
    Rml::ElementDocument* doc = it->second;
    int n_scrollers = 0;
    // walk every element; report those with a live scroll rectangle
    std::function<void(Rml::Element*)> walk = [&](Rml::Element* e) {
        if (e->GetScrollHeight() > e->GetClientHeight() + 1 && e->GetClientHeight() > 0) {
            n_scrollers++;
            out += "[scroll " + e->GetTagName() + (e->GetId().empty() ? "" : "#" + e->GetId())
                 + " scrollH=" + std::to_string((int)e->GetScrollHeight())
                 + " clientH=" + std::to_string((int)e->GetClientHeight())
                 + " scrollTop=" + std::to_string((int)e->GetScrollTop());
            Rml::Element* sb = nullptr;
            for (int i = 0; i < e->GetNumChildren(true); i++) {
                Rml::Element* c = e->GetChild(i);
                if (c->GetTagName().find("scrollbar") != std::string::npos) {
                    sb = c;
                    out += " | scrollbar vis=" + (sb->IsVisible() ? std::string("1") : std::string("0"))
                         + " box=" + std::to_string((int)sb->GetBox().GetSize().x) + "x" + std::to_string((int)sb->GetBox().GetSize().y);
                    for (int j = 0; j < sb->GetNumChildren(true); j++) {
                        Rml::Element* w = sb->GetChild(j);
                        out += " " + w->GetTagName() + "(" + (w->IsVisible() ? "v" : "h")
                             + " " + std::to_string((int)w->GetBox().GetSize().x) + "x" + std::to_string((int)w->GetBox().GetSize().y) + ")";
                    }
                }
            }
            if (!sb) out += " | NO SCROLLBAR ELEMENT";
            out += "]";
        }
        for (int i = 0; i < e->GetNumChildren(); i++) walk(e->GetChild(i));
    };
    walk((Rml::Element*)doc);
    if (n_scrollers == 0) out += "(no overflowing element)";
    return env->NewStringUTF(out.c_str());
}

/** Push one text slot. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nSet(JNIEnv* env, jclass, jstring j_path, jstring j_value) {
    std::string path = jstr(env, j_path);
    auto it = g_text_idx.find(path);
    if (it == g_text_idx.end()) {
        // lazy bind: schemas evolve without native rebuilds (deque keeps all
        // previously bound element pointers stable across this push_back)
        fprintf(stderr, "[rml-bridge] lazy text bind: %s (add it to the boot schema)\n", path.c_str());
        Rml::DataModelConstructor c = g_context ? g_context->GetDataModel("ui") : Rml::DataModelConstructor();
        if (!c) return JNI_FALSE;
        g_texts.push_back(Rml::String());
        if (!c.Bind(bind_key_of(path), &g_texts.back())) { g_texts.pop_back(); return JNI_FALSE; }
        it = g_text_idx.emplace(path, (int)g_texts.size() - 1).first;
    }
    g_texts[it->second] = jstr(env, j_value);
    if (g_prod_model) g_prod_model.DirtyVariable(bind_key_of(path));
    return JNI_TRUE;
}

/** Push one numeric slot. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nSetNum(JNIEnv* env, jclass, jstring j_path, jdouble value) {
    std::string path = jstr(env, j_path);
    auto it = g_num_idx.find(path);
    if (it == g_num_idx.end()) {
        fprintf(stderr, "[rml-bridge] lazy num bind: %s (add it to the boot schema)\n", path.c_str());
        Rml::DataModelConstructor c = g_context ? g_context->GetDataModel("ui") : Rml::DataModelConstructor();
        if (!c) return JNI_FALSE;
        g_nums.push_back(0.0);
        if (!c.Bind(bind_key_of(path), &g_nums.back())) { g_nums.pop_back(); return JNI_FALSE; }
        it = g_num_idx.emplace(path, (int)g_nums.size() - 1).first;
    }
    g_nums[it->second] = value;
    if (g_prod_model) g_prod_model.DirtyVariable(bind_key_of(path));
    return JNI_TRUE;
}

/** Push a whole row list (packed). Units \x1F, fields \x1E, options \x1D.
 *  Field order: s0 s1 s2 s3 s4 s5 f0 f1 f2 f3 i0 i1 opts(label \x1D label...)
 *  Empty fields may be omitted from the tail. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nSetRows(JNIEnv* env, jclass, jstring j_path, jstring j_packed) {
    std::string path = jstr(env, j_path);
    auto it = g_row_idx.find(path);
    if (it == g_row_idx.end()) {
        // lazy bind (same registration gate as nBindRows; deque keeps all
        // previously bound row-list pointers stable across this push_back)
        fprintf(stderr, "[rml-bridge] lazy row bind: %s (add it to the boot schema)\n", path.c_str());
        Rml::DataModelConstructor c = g_context ? g_context->GetDataModel("ui") : Rml::DataModelConstructor();
        if (!c) return JNI_FALSE;
        if (!register_prod_row_types(c)) return JNI_FALSE;
        g_row_lists.push_back(std::vector<ProdRow>());
        if (!c.Bind(bind_key_of(path), &g_row_lists.back())) { g_row_lists.pop_back(); return JNI_FALSE; }
        it = g_row_idx.emplace(path, (int)g_row_lists.size() - 1).first;
    }
    std::string packed = jstr(env, j_packed);
    std::vector<ProdRow>& list = g_row_lists[it->second];
    list.clear();
    if (!packed.empty()) {
        std::vector<std::string> units = split_on(packed, '\x1F');
        list.reserve(units.size());
        for (const std::string& unit : units) {
            if (unit.empty()) continue;
            std::vector<std::string> f = split_on(unit, '\x1E');
            ProdRow row;
            row.s0 = f.size() > 0 ? f[0] : "";
            row.s1 = f.size() > 1 ? f[1] : "";
            row.s2 = f.size() > 2 ? f[2] : "";
            row.s3 = f.size() > 3 ? f[3] : "";
            row.s4 = f.size() > 4 ? f[4] : "";
            row.s5 = f.size() > 5 ? f[5] : "";
            row.f0 = f.size() > 6 ? parse_double(f[6], 0) : 0;
            row.f1 = f.size() > 7 ? parse_double(f[7], 0) : 0;
            row.f2 = f.size() > 8 ? parse_double(f[8], 0) : 0;
            row.f3 = f.size() > 9 ? parse_double(f[9], 0) : 0;
            row.i0 = f.size() > 10 ? parse_int(f[10], 0) : 0;
            row.i1 = f.size() > 11 ? parse_int(f[11], -1) : -1;
            if (f.size() > 12 && !f[12].empty()) {
                std::vector<std::string> opts = split_on(f[12], '\x1D');
                for (const std::string& o : opts) {
                    if (o.empty()) continue;
                    ProdOpt po; po.label = o;
                    row.opts.push_back(po);
                }
            }
            list.push_back(std::move(row));
        }
    }
    if (g_prod_model) g_prod_model.DirtyVariable(bind_key_of(path));
    return JNI_TRUE;
}

/** Load a document under a name. Overlays and screens coexist; visibility
 *  is driven by explicit nShow/nHide calls from the Java screen stack. */
JNIEXPORT jlong JNICALL
Java_bf_ui_rml_RmlUi_nLoadDocument(JNIEnv* env, jclass, jstring j_name, jstring j_path) {
    if (!g_context) return -1;
    std::string name = jstr(env, j_name);
    std::string path = jstr(env, j_path);
    Rml::ElementDocument* doc = g_context->LoadDocument(path);
    if (!doc) return -2;
    // R40 (spec 7.2): force an initial layout so element boxes are queryable
    // before the first nUpdate (paperdoll + all screen geometry probes).
    doc->Show();
    doc->Hide();
    g_docs[name] = doc;
    attach_prod_listeners(doc, name);
    return 1;
}

/** flags: bit0 = focus the document, bit1 = exclusive (hide every other
 *  named document first). Overlays pass bit0 only. */
JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nShow(JNIEnv* env, jclass, jstring j_name, jint flags) {
    if (!g_context) return;
    std::string name = jstr(env, j_name);
    auto it = g_docs.find(name);
    if (it == g_docs.end()) return;
    if (flags & 2) {
        for (auto& kv : g_docs) if (kv.second != it->second) kv.second->Hide();
    }
    it->second->Show();
    if (flags & 1) it->second->Focus();
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nHide(JNIEnv* env, jclass, jstring j_name) {
    if (!g_context) return;
    auto it = g_docs.find(jstr(env, j_name));
    if (it != g_docs.end()) it->second->Hide();
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nFocusDocument(JNIEnv* env, jclass, jstring j_name) {
    if (!g_context) return;
    auto it = g_docs.find(jstr(env, j_name));
    if (it != g_docs.end()) it->second->Focus();
}

/** Programmatic control state set: value/checked/selected - with forwarding
 *  suppressed so the Java side never receives its own echo. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nSetControlValue(JNIEnv* env, jclass, jstring j_doc, jstring j_id,
                                       jstring j_value) {
    if (!g_context) return JNI_FALSE;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return JNI_FALSE;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return JNI_FALSE;
    g_suppress_forward++;
    el->SetAttribute("value", Rml::String(jstr(env, j_value)));
    g_suppress_forward--;
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nSetClass(JNIEnv* env, jclass, jstring j_doc, jstring j_id,
                                jstring j_class, jboolean on) {
    if (!g_context) return JNI_FALSE;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return JNI_FALSE;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return JNI_FALSE;
    el->SetClass(Rml::String(jstr(env, j_class)), on == JNI_TRUE);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nSetAttribute(JNIEnv* env, jclass, jstring j_doc, jstring j_id,
                                    jstring j_attr, jstring j_value) {
    if (!g_context) return JNI_FALSE;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return JNI_FALSE;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return JNI_FALSE;
    el->SetAttribute(Rml::String(jstr(env, j_attr)), Rml::String(jstr(env, j_value)));
    return JNI_TRUE;
}

/** Read any attribute (tests + the paperdoll rect sync). */
JNIEXPORT jstring JNICALL
Java_bf_ui_rml_RmlUi_nGetAttribute(JNIEnv* env, jclass, jstring j_doc, jstring j_id,
                                    jstring j_attr) {
    if (!g_context) return nullptr;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return nullptr;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return nullptr;
    Rml::String v = el->GetAttribute<Rml::String>(jstr(env, j_attr), "");
    return env->NewStringUTF(v.c_str());
}

JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nGetElementBox(JNIEnv* env, jclass, jstring j_doc, jstring j_id,
                                     jfloatArray out) {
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
Java_bf_ui_rml_RmlUi_nClickElementById(JNIEnv* env, jclass, jstring j_doc, jstring j_id) {
    if (!g_context) return;
    auto it = g_docs.find(jstr(env, j_doc));
    if (it == g_docs.end()) return;
    Rml::Element* el = it->second->GetElementById(jstr(env, j_id));
    if (!el) return;
    el->Focus();
    el->Click();
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nMouseMoved(JNIEnv*, jclass, jint x, jint y) {
    if (g_context) g_context->ProcessMouseMove(x, y, 0);
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nMouseButtonDown(JNIEnv*, jclass, jint button) {
    if (g_context) g_context->ProcessMouseButtonDown(button, 0);
}

// R28-verify F2: the modifier-aware press path - the Java host's
// mouseDown(button, mods) receives GLFW modifier bits from the input
// controller, and RmlUi's key_modifier_state uses the SAME bit layout
// (shift=1<<0, ctrl=1<<1, alt=1<<2, meta=1<<3), so the state passes through
// verbatim and rides the event into ProdForwardListener's mods packing.
JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nMouseButtonDownMods(JNIEnv*, jclass, jint button, jint mods) {
    if (g_context) g_context->ProcessMouseButtonDown(button, (int)mods);
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nMouseButtonUp(JNIEnv*, jclass, jint button) {
    if (g_context) g_context->ProcessMouseButtonUp(button, 0);
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nMouseLeave(JNIEnv*, jclass) {
    if (g_context) g_context->ProcessMouseLeave();
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nScroll(JNIEnv*, jclass, jint delta) {
    if (g_context) g_context->ProcessMouseWheel((float)(-delta), 0);
}

JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nKeyDown(JNIEnv*, jclass, jint glfw_key, jint mods) {
    if (!g_context) return JNI_FALSE;
    int key = rml_key_of(glfw_key);
    if (key < 0) return JNI_FALSE;
    return g_context->ProcessKeyDown((Rml::Input::KeyIdentifier)key, rml_mods_of(mods)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nTextInput(JNIEnv* env, jclass, jstring j_text) {
    if (!g_context) return;
    std::string text = jstr(env, j_text);
    g_context->ProcessTextInput(Rml::String(text.begin(), text.end()));
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nUpdate(JNIEnv*, jclass, jfloat) {
    if (g_context) g_context->Update();
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nRender(JNIEnv*, jclass) {
    if (!g_context) return;
    GLint prev_blend_src = 1, prev_blend_dst = 1;
    g_glGetIntegerv(0x0BE1, &prev_blend_src);
    g_glGetIntegerv(0x0BE2, &prev_blend_dst);
    int depth_was = g_glIsEnabled(GL_DEPTH_TEST);
    int blend_was = g_glIsEnabled(GL_BLEND);
    int cull_was = g_glIsEnabled(0x0B44);
    int scissor_was = g_glIsEnabled(GL_SCISSOR_TEST);
    GLint prev_program = 0, prev_vao = 0, prev_tex = 0;
    GLint scissor_box[4] = {0, 0, 0, 0};
    g_glGetIntegerv(GL_CURRENT_PROGRAM, &prev_program);
    g_glGetIntegerv(GL_VERTEX_ARRAY_BINDING, &prev_vao);
    g_glGetIntegerv(GL_TEXTURE_BINDING_2D, &prev_tex);
    if (scissor_was) g_glGetIntegerv(0x0C10 /*GL_SCISSOR_BOX*/, scissor_box);
    g_glDisable(GL_DEPTH_TEST);
    g_glDisable(0x0B44);
    g_glEnable(GL_BLEND);
    g_glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    g_context->Render();
    if (!scissor_was) g_glDisable(GL_SCISSOR_TEST);
    else { g_glEnable(GL_SCISSOR_TEST); g_glScissor(scissor_box[0], scissor_box[1], scissor_box[2], scissor_box[3]); }
    g_glBindVertexArray((GLuint)prev_vao);
    g_glBindTexture(GL_TEXTURE_2D, (GLuint)prev_tex);
    g_glUseProgram((GLuint)prev_program);
    g_glBlendFuncSeparate(prev_blend_src, prev_blend_dst, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
    if (!blend_was) g_glDisable(GL_BLEND);
    if (depth_was) g_glEnable(GL_DEPTH_TEST);
    if (cull_was) g_glEnable(0x0B44);
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nResize(JNIEnv*, jclass, jint w, jint h) {
    if (!g_context) return;
    g_context->SetDimensions(Rml::Vector2i(w, h));
    g_render.set_viewport(w, h);
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nSetDensity(JNIEnv*, jclass, jfloat dpi) {
    if (g_context) g_context->SetDensityIndependentPixelRatio(dpi);
}

/** Close the whole UI (hide every named document). */
JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nHideAll(JNIEnv*, jclass) {
    // STAGE-2 FIX: the one export that iterated g_docs with no context
    // guard at all - after a teardown that is a guaranteed use-after-free.
    if (!g_context) return;
    for (auto& kv : g_docs) kv.second->Hide();
}

/** True when the mouse pointer is over any visible RmlUi element with the
 *  given class (the Java side uses this to suppress world clicks under
 *  overlapping panels). Empty class: any interactive element. */
JNIEXPORT jboolean JNICALL
Java_bf_ui_rml_RmlUi_nIsPointOverUi(JNIEnv*, jclass, jint x, jint y) {
    if (!g_context) return JNI_FALSE;
    Rml::Element* el = g_context->GetElementAtPoint(Rml::Vector2f((float)x, (float)y));
    return el ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nShutdown(JNIEnv*, jclass) {
    // R25 (W-N): the guarded full teardown (documents -> cached pointers ->
    // Rml::Shutdown, exactly once). Without it the ~2200 live elements
    // outlived the process and the .so's static element-pool destructor
    // walked their freed parent chains (Rml::Element::GetAddress+0x17) -
    // the leaked-element WARN flood plus the 9/9-session exit SIGSEGV.
    rml_bridge_full_shutdown();
    fprintf(stderr, "[rml-bridge] shutdown: context + documents released\n");
}

JNIEXPORT void JNICALL
Java_bf_ui_rml_RmlUi_nExitNow(JNIEnv*, jclass, jint code) { fflush(nullptr); _exit(code); }

} // extern "C"
