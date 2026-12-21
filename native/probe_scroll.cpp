// STAGE-3B scrollbar isolation probe: load the REAL strata.rcss + a mini
// document with an overflowing .st-scroll u-col, force layout, and dump the
// scrollbar element tree state. No GL, no bridge - pure layout queries.
#include <RmlUi/Core.h>
#include <RmlUi/Core/Context.h>
#include <RmlUi/Core/Element.h>
#include <RmlUi/Core/ElementDocument.h>
#include <RmlUi/Core/StyleSheetSpecification.h>
#include <cstdio>
#include <string>
#include <fstream>
#include <sstream>

static std::string slurp(const char* p) {
    std::ifstream f(p, std::ios::binary);
    std::stringstream ss; ss << f.rdbuf();
    return ss.str();
}

class SysFile : public Rml::FileInterface {
public:
    Rml::FileHandle Open(const Rml::String& path) override {
        FILE* f = fopen(path.c_str(), "rb");
        return (Rml::FileHandle)(uintptr_t)f;
    }
    void Close(Rml::FileHandle h) override { fclose((FILE*)(uintptr_t)h); }
    size_t Read(void* buf, size_t n, Rml::FileHandle h) override {
        return fread(buf, 1, n, (FILE*)(uintptr_t)h);
    }
    bool Seek(Rml::FileHandle h, long off, int origin) override {
        return fseek((FILE*)(uintptr_t)h, off, origin) == 0;
    }
    size_t Length(Rml::FileHandle h) override {
        FILE* f = (FILE*)(uintptr_t)h;
        long cur = ftell(f); fseek(f, 0, SEEK_END);
        long len = ftell(f); fseek(f, cur, SEEK_SET);
        return (size_t)len;
    }
    size_t Tell(Rml::FileHandle h) override { return (size_t)ftell((FILE*)(uintptr_t)h); }
};

static void dump_tree(Rml::Element* e, int depth, int& sb_count) {
    for (int i = 0; i < e->GetNumChildren(true); i++) {
        Rml::Element* c = e->GetChild(i);
        const Rml::String& tag = c->GetTagName();
        if (tag.find("scrollbar") != Rml::String::npos || tag.find("slider") != Rml::String::npos) {
            Rml::Box b = c->GetBox();
            Rml::Vector2f off = c->GetAbsoluteOffset();
            printf("%*s[%s] box=(%.0f,%.0f %.0fx%.0f) off=(%.0f,%.0f)\n",
                   depth * 2, "", tag.c_str(),
                   off.x, off.y,
                   b.GetSize().x, b.GetSize().y,
                   off.x, off.y);
            sb_count++;
        }
        dump_tree(c, depth + 1, sb_count);
    }
}

static int geo_total = 0;
static int geo_scrollbar_zone = 0;
static float sb_min_x = 1e9f, sb_max_x = -1e9f, sb_min_y = 1e9f, sb_max_y = -1e9f;

class NullRender : public Rml::RenderInterface {
public:
    struct Geo { float x0,y0,x1,y1; };
    std::vector<Geo> geos;
    bool scissor_on = false;
    Rml::Rectanglei scissor;
    void RenderGeometry(Rml::CompiledGeometryHandle h, Rml::Vector2f translation, Rml::TextureHandle) override {
        Geo* g = (Geo*)h;
        float x0 = g->x0 + translation.x, y0 = g->y0 + translation.y, x1 = g->x1 + translation.x, y1 = g->y1 + translation.y;
        geo_total++;
        if (x1 - x0 > 3.0f || y1 - y0 > 3.0f) {
            static int n = 0;
            if (n < 80) {
                n++;
                printf("GEOM#%d x %.0f..%.0f y %.0f..%.0f | scissor=%s [%d,%d %dx%d]\n",
                       n, x0, x1, y0, y1, scissor_on ? "ON" : "off",
                       scissor_on ? scissor.Left() : -1, scissor_on ? scissor.Top() : -1,
                       scissor_on ? scissor.Width() : -1, scissor_on ? scissor.Height() : -1);
            }
        }
        if (x0 >= 1580.0f && x1 <= 1610.0f && (y1 - y0) > 20.0f) {
            geo_scrollbar_zone++;
            sb_min_x = std::min(sb_min_x, x0); sb_max_x = std::max(sb_max_x, x1);
            sb_min_y = std::min(sb_min_y, y0); sb_max_y = std::max(sb_max_y, y1);
        }
    }
    Rml::CompiledGeometryHandle CompileGeometry(Rml::Span<const Rml::Vertex> vertices, Rml::Span<const int>) override {
        float x0=1e9f,y0=1e9f,x1=-1e9f,y1=-1e9f;
        for (auto& v : vertices) { x0=std::min(x0,v.position.x); y0=std::min(y0,v.position.y); x1=std::max(x1,v.position.x); y1=std::max(y1,v.position.y); }
        geos.push_back({x0,y0,x1,y1});
        return (Rml::CompiledGeometryHandle)&geos.back();
    }
    void ReleaseGeometry(Rml::CompiledGeometryHandle) override {}
    void SetTransform(const Rml::Matrix4f*) override {}
    Rml::TextureHandle LoadTexture(Rml::Vector2i&, const Rml::String&) override { return 0; }
    Rml::TextureHandle GenerateTexture(Rml::Span<const Rml::byte>, Rml::Vector2i) override { return 0; }
    void ReleaseTexture(Rml::TextureHandle) override {}
    void EnableScissorRegion(bool e) override { scissor_on = e; }
    void SetScissorRegion(Rml::Rectanglei r) override { scissor = r; }
};

int main() {
    static SysFile sysfile;
    Rml::SetFileInterface(&sysfile);
    Rml::Initialise();
    Rml::LoadFontFace("../src/main/resources/fonts/ChakraPetch-Regular.ttf", "ChakraPetch");
    Rml::LoadFontFace("../src/main/resources/fonts/Barlow-Regular.ttf", "Barlow");
    Rml::LoadFontFace("../src/main/resources/fonts/IBMPlexMono-Regular.ttf", "IBMPlexMono");
    Rml::LoadFontFace("fonts/DejaVuSans.ttf", "Strata");

    static NullRender nullrender;
    Rml::Context* ctx = Rml::CreateContext("probe", Rml::Vector2i(1280, 720), &nullrender);
    Rml::ElementDocument* doc = ctx->LoadDocument("probe_scroll.rml");
    if (!doc) { printf("DOC LOAD FAILED\n"); return 1; }
    doc->Show();
    ctx->Update();
    // settle two passes so the flex relayout + scrollbar creation complete
    ctx->Update();

    // find the scroll container
    Rml::Element* sc = doc->GetElementById("scroller");
    if (!sc) { printf("no #scroller\n"); return 1; }
    if (Rml::PropertyId p; true) {}
    {
        const Rml::Property* ox = sc->GetProperty("overflow-x");
        const Rml::Property* oy = sc->GetProperty("overflow-y");
        printf("overflow-x: %s | overflow-y: %s\n",
               ox ? ox->Get<Rml::String>().c_str() : "(none)",
               oy ? oy->Get<Rml::String>().c_str() : "(none)");
        printf("display: %s | position: %s\n",
               sc->GetProperty("display") ? sc->GetProperty("display")->Get<Rml::String>().c_str() : "(default inline)",
               sc->GetProperty("position") ? sc->GetProperty("position")->Get<Rml::String>().c_str() : "(static)");
    }
    printf("scroll top=%.1f left=%.1f  scrollHeight=%.0f clientHeight=%.0f\n",
           sc->GetScrollTop(), sc->GetScrollLeft(),
           (float)sc->GetScrollHeight(), (float)sc->GetClientHeight());
    int sb = 0;
    dump_tree(sc, 0, sb);
    printf("scrollbar-ish elements: %d\n", sb);
    // inspect every scrollbar descendant's computed state
    for (int i = 0; i < sc->GetNumChildren(true); i++) {
        Rml::Element* c = sc->GetChild(i);
        if (c->GetTagName().find("scrollbar") == Rml::String::npos) continue;
        for (int j = 0; j < c->GetNumChildren(true); j++) {
            Rml::Element* w = c->GetChild(j);
            const Rml::Property* bg = w->GetProperty("background-color");
            printf("[%s] IsVisible=%d bg=%s w=%.0f h=%.0f\n", w->GetTagName().c_str(), (int)w->IsVisible(),
                   bg ? bg->Get<Rml::String>().c_str() : "(inherit)",
                   w->GetBox().GetSize().x, w->GetBox().GetSize().y);
        }
        printf("[scrollbar] IsVisible=%d bg=%s\n", (int)c->IsVisible(),
               c->GetProperty("background-color") ? c->GetProperty("background-color")->Get<Rml::String>().c_str() : "(none)");
    }
    ctx->Render();
    printf("geometry total: %d | in scrollbar zone (x380-410, tall): %d\n", geo_total, geo_scrollbar_zone);
    if (geo_scrollbar_zone)
        printf("scrollbar zone geometry bounds: x %.0f..%.0f y %.0f..%.0f\n", sb_min_x, sb_max_x, sb_min_y, sb_max_y);
    return 0;
}
