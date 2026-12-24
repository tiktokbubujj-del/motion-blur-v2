package pl.nograin;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.option.KeyBinding;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MotionBlur {
    /** 0..1, pozycja suwaka */
    static double strength = 0;
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("nograin_blur.txt");
    private static int program, vao, texture, width, height, alphaLoc;
    private static boolean hasHistory;

    static void init() {
        try { strength = Math.clamp(Double.parseDouble(Files.readString(CONFIG).trim()), 0, 1); }
        catch (Exception ignored) { }

        KeyBinding key = KeyBindingHelper.registerKeyBinding(
                new KeyBinding("Motion blur (suwak)", GLFW.GLFW_KEY_B, "NoGrain"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.wasPressed()) client.setScreen(new BlurScreen());
            if (client.world == null) hasHistory = false;
        });
        WorldRenderEvents.END.register(context -> render());
    }

    static void save() {
        try { Files.writeString(CONFIG, Double.toString(strength)); }
        catch (Exception e) { e.printStackTrace(); }
    }

    private static void render() {
        if (strength <= 0) { hasHistory = false; return; }
        Framebuffer main = MinecraftClient.getInstance().getFramebuffer();

        // zapamiętanie stanu OpenGL, żeby po sobie posprzątać
        int oldProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int oldVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int oldFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int oldReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int oldTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int oldSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);

        if (program == 0) createProgram();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, main.fbo);
        GL33.glBindSampler(0, 0);
        if (texture == 0 || width != main.textureWidth || height != main.textureHeight) createTexture(main);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);

        if (hasHistory) {
            GL11.glViewport(0, 0, width, height);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
            GL20.glUseProgram(program);
            // maks. 0.85, żeby obraz się nie "zawiesił"
            GL20.glUniform1f(alphaLoc, (float) (strength * 0.85));
            GL30.glBindVertexArray(vao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        }
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        hasHistory = true;

        // przywrócenie stanu
        GL20.glUseProgram(oldProgram);
        GL30.glBindVertexArray(oldVao);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, oldTex);
        GL33.glBindSampler(0, oldSampler);
        GL13.glActiveTexture(oldActive);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, oldFbo);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldReadFbo);
        GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
        set(GL11.GL_BLEND, blend);
        set(GL11.GL_DEPTH_TEST, depth);
        set(GL11.GL_CULL_FACE, cull);
        set(GL11.GL_SCISSOR_TEST, scissor);
        GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
    }

    private static void set(int cap, boolean on) {
        if (on) GL11.glEnable(cap); else GL11.glDisable(cap);
    }

    private static void createTexture(Framebuffer main) {
        if (texture != 0) GL11.glDeleteTextures(texture);
        width = main.textureWidth;
        height = main.textureHeight;
        texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        hasHistory = false;
    }

    private static void createProgram() {
        int vs = compile(GL20.GL_VERTEX_SHADER, """
                #version 150
                out vec2 uv;
                void main() {
                    uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
                }""");
        int fs = compile(GL20.GL_FRAGMENT_SHADER, """
                #version 150
                uniform sampler2D prev;
                uniform float alpha;
                in vec2 uv;
                out vec4 color;
                void main() { color = vec4(texture(prev, uv).rgb, alpha); }""");
        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vs);
        GL20.glAttachShader(program, fs);
        GL20.glLinkProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0)
            throw new IllegalStateException(GL20.glGetProgramInfoLog(program));
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        alphaLoc = GL20.glGetUniformLocation(program, "alpha");
        vao = GL30.glGenVertexArrays();
    }

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
            throw new IllegalStateException(GL20.glGetShaderInfoLog(shader));
        return shader;
    }
}
