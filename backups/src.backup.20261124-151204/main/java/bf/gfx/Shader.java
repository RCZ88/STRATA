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
                out.add(nm + " : " + typeName(type.get(0)) + (size.get(0) > 1 ? "[" + size.get(0) + "]" : ""));
            }
        }
        return out;
    }
    public void require(String name, int expectedType) {
        int got = typeOf(name);
        if (got == 0) throw new IllegalStateException("Shader uniform '" + name + "' absent (program " + id + ").");
        if (got != expectedType)
            throw new IllegalStateException("Shader uniform '" + name + "' is " + typeName(got) + " but must be " + typeName(expectedType));
    }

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
        uniform vec3 uCam; uniform float uDay; uniform vec3 uFog;
        uniform float uFogStart, uFogEnd; uniform int uAlphaTest;
        uniform int uDebug;
        uniform float uTime; uniform int uWaterLayer; uniform vec3 uSunDir;
        out vec4 frag;
        vec3 hue(float h){ vec3 p=abs(fract(h+vec3(0.0,0.6667,0.3333))*6.0-3.0); return clamp(p-1.0,0.0,1.0); }
        vec3 aces(vec3 x){ return clamp((x*(2.51*x+0.03))/(x*(2.43*x+0.59)+0.14),0.0,1.0); }
        void main() {
            vec2 uv = vUV;
            bool isWater = (vLayer == uWaterLayer);
            if (isWater) uv += vec2(sin(uTime*1.3+vWorld.z*0.8), cos(uTime*1.1+vWorld.x*0.8))*0.04;
            vec4 tex = texture(uTex, vec3(uv, float(vLayer)));
            if (uAlphaTest == 1 && tex.a < 0.5) discard;
            vec3 N = normalize(cross(dFdx(vWorld), dFdy(vWorld)));
            float ndl = max(dot(N, uSunDir), 0.0);
            vec3 sun = vec3(1.0,0.95,0.85) * ndl * uDay * 0.6;
            vec3 l = max(max(vec3(vSky*uDay), vec3(1.0,0.82,0.62)*vBlock), vec3(0.035));
            l += sun * vSky;
            vec3 lit = tex.rgb * l * vShade;
            if (isWater) {
                vec3 V = normalize(uCam - vWorld);
                vec3 Hv = normalize(uSunDir + V);
                lit += vec3(1.0,0.98,0.9) * pow(max(dot(N,Hv),0.0),80.0) * uDay * 0.7;
                lit = mix(lit, vec3(0.2,0.5,0.9)*max(uDay,0.3), 0.15);
            }
            float fog = smoothstep(uFogStart, uFogEnd, distance(vWorld, uCam));
            vec3 o = mix(lit, uFog, fog);
            o = aces(o * 1.15);
            if      (uDebug == 1) o = tex.rgb;
            else if (uDebug == 2) o = vec3(vSky);
            else if (uDebug == 3) o = vec3(vBlock);
            else if (uDebug == 4) o = vec3(vShade);
            else if (uDebug == 5) o = vec3(fract(vUV),0.0);
            else if (uDebug == 6) o = hue(float(vLayer)/58.0);
            else if (uDebug == 7) o = l;
            frag = vec4(o, tex.a);
        }
        """;

    public static final String SKY_VS = """
        #version 450 core
        out vec2 vNdc;
        void main(){
            vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
            vNdc = p*2.0-1.0;
            gl_Position = vec4(vNdc, 0.0, 1.0);
        }
        """;

    public static final String SKY_FS = """
        #version 450 core
        in vec2 vNdc;
        uniform mat4 uInvVP;
        uniform vec3 uCam, uSunDir;
        uniform float uDay, uTime;
        out vec4 frag;
        float hash(vec2 p){ return fract(sin(dot(p, vec2(12.9898,78.233)))*43758.5453); }
        void main(){
            vec4 w = uInvVP * vec4(vNdc, 1.0, 1.0);
            vec3 rd = normalize(w.xyz/w.w - uCam);
            float t = clamp(rd.y*0.5+0.5, 0.0, 1.0);
            vec3 dayTop = vec3(0.30,0.55,0.95), dayHor = vec3(0.68,0.82,0.96);
            vec3 nightTop = vec3(0.01,0.02,0.06), nightHor = vec3(0.04,0.05,0.12);
            vec3 top = mix(nightTop, dayTop, uDay);
            vec3 hor = mix(nightHor, dayHor, uDay);
            vec3 col = mix(hor, top, pow(t,1.5));
            float sd = max(dot(rd,uSunDir),0.0);
            col += vec3(1.0,0.9,0.7)*pow(sd,900.0)*5.0;
            col += vec3(1.0,0.7,0.4)*pow(sd,8.0)*0.2*uDay;
            float night = 1.0-uDay;
            if (night > 0.15 && rd.y > 0.0) {
                vec2 suv = rd.xz/(rd.y+0.0001)*60.0;
                float s = hash(floor(suv));
                if (s > 0.997) col += vec3(1.0)*(0.4+0.6*hash(floor(suv)+7.0))*night;
            }
            frag = vec4(col,1.0);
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
