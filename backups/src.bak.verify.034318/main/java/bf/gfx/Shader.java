package bf.gfx;

import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL45.*;

public final class Shader implements AutoCloseable {
    public final int id;
    private final Map<String, Integer> locs = new HashMap<>();

    public Shader(String vsSrc, String fsSrc) {
        int vs = compile(GL_VERTEX_SHADER, vsSrc);
        int fs = compile(GL_FRAGMENT_SHADER, fsSrc);
        id = glCreateProgram();
        glAttachShader(id, vs);
        glAttachShader(id, fs);
        glLinkProgram(id);
        if (glGetProgrami(id, GL_LINK_STATUS) == GL_FALSE)
            throw new RuntimeException("Link failed: " + glGetProgramInfoLog(id));
        glDeleteShader(vs);
        glDeleteShader(fs);
    }

    private static int compile(int type, String src) {
        int s = glCreateShader(type);
        glShaderSource(s, src);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) == GL_FALSE)
            throw new RuntimeException("Compile failed: " + glGetShaderInfoLog(s));
        return s;
    }
    private static int boundProgram = -1;

    public void use() { glUseProgram(id); boundProgram = id; }

    private void ensure() { if (boundProgram != id) { glUseProgram(id); boundProgram = id; } }

    public int loc(String n) { return locs.computeIfAbsent(n, k -> glGetUniformLocation(id, k)); }

    public void setMat4(String n, Matrix4f m) {
        ensure();
        try (MemoryStack st = MemoryStack.stackPush()) {
            glUniformMatrix4fv(loc(n), false, m.get(st.mallocFloat(16)));
        }
    }
    public void set1i(String n, int v) { ensure(); glUniform1i(loc(n), v); }
    public void set1f(String n, float v) { ensure(); glUniform1f(loc(n), v); }
    public void set2f(String n, float a, float b) { ensure(); glUniform2f(loc(n), a, b); }
    public void set3f(String n, float a, float b, float c) { ensure(); glUniform3f(loc(n), a, b, c); }
    public void set4f(String n, float a, float b, float c, float d) { ensure(); glUniform4f(loc(n), a, b, c, d); }

    @Override public void close() { glDeleteProgram(id); if (boundProgram == id) boundProgram = -1; }
    // ---------------- introspection / self-validation ----------------

    public static String typeName(int t) {
        if (t == GL_SAMPLER_2D) return "SAMPLER_2D";
        if (t == GL_SAMPLER_2D_ARRAY) return "SAMPLER_2D_ARRAY";
        if (t == GL_FLOAT) return "FLOAT";
        if (t == GL_INT) return "INT";
        if (t == GL_FLOAT_VEC2) return "VEC2";
        if (t == GL_FLOAT_VEC3) return "VEC3";
        if (t == GL_FLOAT_VEC4) return "VEC4";
        if (t == GL_FLOAT_MAT4) return "MAT4";
        return "0x" + Integer.toHexString(t);
    }

    public int typeOf(String name) {
        int n = glGetProgrami(id, GL_ACTIVE_UNIFORMS);
        try (MemoryStack st = MemoryStack.stackPush()) {
            IntBuffer size = st.mallocInt(1), type = st.mallocInt(1);
            for (int i = 0; i < n; i++) {
                size.clear(); type.clear();
                String s = glGetActiveUniform(id, i, 256, size, type);
                if (name.equals(s)) return type.get(0);
            }
        }
        return 0;
    }

    public List<String> activeUniforms() {
        List<String> out = new ArrayList<>();
        int n = glGetProgrami(id, GL_ACTIVE_UNIFORMS);
        try (MemoryStack st = MemoryStack.stackPush()) {
            IntBuffer size = st.mallocInt(1), type = st.mallocInt(1);
            for (int i = 0; i < n; i++) {
                size.clear(); type.clear();
                String nm = glGetActiveUniform(id, i, 256, size, type);
                out.add(nm + " : " + typeName(type.get(0))
                        + (size.get(0) > 1 ? "[" + size.get(0) + "]" : ""));
            }
        }
        return out;
    }

    /** Fails loudly at startup instead of rendering the font atlas onto everything. */
    public void require(String name, int expectedType) {
        int got = typeOf(name);
        if (got == 0)
            throw new IllegalStateException("Shader uniform '" + name + "' absent (program " + id
                    + "). Shader.java is stale or the GLSL was optimised out.");
        if (got != expectedType)
            throw new IllegalStateException("Shader uniform '" + name + "' is " + typeName(got)
                    + " but must be " + typeName(expectedType)
                    + ". Replace bf/gfx/Shader.java with the current version — old sampler2D"
                    + " fragment shaders sample the ASCII font atlas and render letters everywhere.");
    }

    // ---------------- GLSL ----------------

    public static final String CHUNK_VS = """
        #version 450 core
        layout(location=0) in vec3 aPos;
        layout(location=1) in vec2 aUV;
        layout(location=2) in float aLayer;
        layout(location=3) in float aShade;
        layout(location=4) in float aSky;
        layout(location=5) in float aBlock;
        uniform mat4 uVP;
        uniform vec3 uChunk;
        out vec3 vWorld; out vec2 vUV; flat out int vLayer;
        out float vShade; out float vSky; out float vBlock;
        void main() {
            vec3 w = aPos + uChunk;
            vWorld = w; vUV = aUV; vLayer = int(aLayer + 0.5);
            vShade = aShade; vSky = aSky; vBlock = aBlock;
            gl_Position = uVP * vec4(w, 1.0);
        }
        """;

    public static final String CHUNK_FS = """
#version 450 core
in vec3 vWorld; in vec2 vUV; flat in int vLayer;
in float vShade; in float vSky; in float vBlock;
uniform highp sampler2DArray uTex;
uniform vec3 uCam, uFog, uSunDir, uSunCol, uSkyCol;
uniform float uDay, uFogStart, uFogEnd, uTime, uExposure;
uniform int uAlphaTest, uDebug, uWaterLayer;
out vec4 frag;
vec3 hue(float h){ vec3 p=abs(fract(h+vec3(0.0,0.6667,0.3333))*6.0-3.0); return clamp(p-1.0,0.0,1.0); }
vec3 aces(vec3 x){ return clamp((x*(2.51*x+0.03))/(x*(2.43*x+0.59)+0.14),0.0,1.0); }
void main() {
    vec2 uv = vUV;
    bool wet = (vLayer == uWaterLayer);
    if (wet) uv += vec2(sin(uTime*0.7+vWorld.z*0.6), cos(uTime*0.55+vWorld.x*0.6))*0.035;
    vec4 tex = texture(uTex, vec3(uv, float(vLayer)));
    if (uAlphaTest == 1 && tex.a < 0.5) discard;

    vec3 N = normalize(cross(dFdx(vWorld), dFdy(vWorld)));
    vec3 V = normalize(uCam - vWorld);
    if (dot(N,V) < 0.0) N = -N;

    float ndl = max(dot(N, uSunDir), 0.0);
    float wrap = ndl*0.85 + 0.15;
    vec3 sun = uSunCol * wrap * vSky * uDay;
    vec3 sky = uSkyCol * (0.35 + 0.65*(N.y*0.5+0.5)) * vSky * uDay;
    vec3 torch = vec3(1.0,0.72,0.42) * vBlock * 1.35;
    vec3 L = max(sun + sky, torch);
    L = max(L, vec3(0.028));

    vec3 H = normalize(uSunDir + V);
    float rough = wet ? 0.06 : 0.75;
    float spec = pow(max(dot(N,H),0.0), mix(8.0, 900.0, 1.0-rough)) * (1.0-rough);
    float fres = 0.02 + 0.98*pow(1.0-max(dot(N,V),0.0),5.0);
    vec3 col = tex.rgb * L * vShade + uSunCol*spec*vSky*uDay*(wet?2.5:0.25);
    if (wet) col = mix(col, uSkyCol*1.2, fres*0.55);

    float d = distance(vWorld, uCam);
    col = mix(col, uFog, smoothstep(uFogStart, uFogEnd, d));
    col = aces(col * uExposure);
    vec2 q = gl_FragCoord.xy / vec2(textureSize(uTex,0).xy*0.0 + 1.0);
    if      (uDebug==1) col = tex.rgb;
    else if (uDebug==2) col = vec3(vSky);
    else if (uDebug==3) col = vec3(vBlock);
    else if (uDebug==4) col = vec3(vShade);
    else if (uDebug==5) col = vec3(fract(vUV),0.0);
    else if (uDebug==6) col = hue(float(vLayer)/58.0);
    else if (uDebug==7) col = N*0.5+0.5;
    frag = vec4(col, tex.a);
}
""";

    public static final String SKY_VS = """
#version 450 core
out vec2 vNdc;
void main(){
    vec2 p = vec2((gl_VertexID<<1)&2, gl_VertexID&2);
    vNdc = p*2.0-1.0;
    gl_Position = vec4(vNdc, 1.0, 1.0);
}
""";
public static final String SKY_FS = """
#version 450 core
in vec2 vNdc;
uniform mat4 uInvVP;
uniform vec3 uCam, uSunDir, uSunCol, uZenith, uHorizon;
uniform float uDay, uTime, uExposure;
out vec4 frag;
vec3 aces(vec3 x){ return clamp((x*(2.51*x+0.03))/(x*(2.43*x+0.59)+0.14),0.0,1.0); }
float hash(vec3 p){ return fract(sin(dot(p,vec3(12.9898,78.233,45.164)))*43758.5453); }
void main(){
    vec4 w = uInvVP*vec4(vNdc,1.0,1.0);
    vec3 rd = normalize(w.xyz/w.w - uCam);
    float t = pow(clamp(rd.y*0.5+0.5,0.0,1.0), 0.62);
    vec3 col = mix(uHorizon, uZenith, t);
    float sd = max(dot(rd, uSunDir), 0.0);
    col += uSunCol * pow(sd, 1400.0) * 14.0;
    col += uSunCol * pow(sd, 22.0) * 0.30;
    if (uDay < 0.35 && rd.y > 0.0) {
        vec3 g = floor(rd*260.0);
        float s = hash(g);
        if (s > 0.9975) col += vec3(0.9,0.94,1.0)*(s-0.9975)*380.0*(1.0-uDay/0.35);
    }
    col = mix(col, uHorizon, pow(1.0-abs(rd.y), 9.0)*0.55);
    frag = vec4(aces(col*uExposure), 1.0);
}
""";

public static final String LINE_VS = """
        #version 450 core
        layout(location=0) in vec3 aPos;
        uniform mat4 uVP;
        void main() { gl_Position = uVP * vec4(aPos, 1.0); }
        """;

    public static final String LINE_FS = """
        #version 450 core
        uniform vec4 uColor;
        out vec4 frag;
        void main() { frag = uColor; }
        """;

    public static final String HUD_VS = """
        #version 450 core
        layout(location=0) in vec2 aPos;
        layout(location=1) in vec2 aUV;
        layout(location=2) in vec4 aColor;
        layout(location=3) in float aLayer;
        uniform vec2 uScreen;
        out vec2 vUV; out vec4 vColor; flat out int vLayer;
        void main() {
            vUV = aUV; vColor = aColor; vLayer = int(aLayer + 0.5);
            gl_Position = vec4(aPos.x / uScreen.x * 2.0 - 1.0, 1.0 - aPos.y / uScreen.y * 2.0, 0.0, 1.0);
        }
        """;

    public static final String HUD_FS = """
        #version 450 core
        in vec2 vUV; in vec4 vColor; flat in int vLayer;
        uniform highp sampler2D uFont;
        uniform highp sampler2DArray uAtlas;
        uniform int uMode;
        out vec4 frag;
        void main() {
            vec4 t = vec4(1.0);
            if (uMode == 1) t = texture(uFont, vUV);
            else if (uMode == 2) t = texture(uAtlas, vec3(vUV, float(vLayer)));
            frag = vColor * t;
            if (frag.a < 0.01) discard;
        }
        """;

    public static final String PART_VS = """
        #version 450 core
        layout(location=0) in vec3 aPos;
        layout(location=1) in vec2 aUV;
        layout(location=2) in float aLayer;
        layout(location=3) in float aLight;
        uniform mat4 uVP;
        out vec2 vUV; flat out int vLayer; out float vLight;
        void main() {
            vUV = aUV; vLayer = int(aLayer + 0.5); vLight = aLight;
            gl_Position = uVP * vec4(aPos, 1.0);
        }
        """;

    public static final String PART_FS = """
        #version 450 core
        in vec2 vUV; flat in int vLayer; in float vLight;
        uniform highp sampler2DArray uTex;
        out vec4 frag;
        void main() {
            vec4 t = texture(uTex, vec3(vUV, float(vLayer)));
            if (t.a < 0.5) discard;
            frag = vec4(t.rgb * vLight, 1.0);
        }
        """;
}