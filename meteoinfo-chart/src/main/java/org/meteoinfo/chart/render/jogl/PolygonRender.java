package org.meteoinfo.chart.render.jogl;

import com.jogamp.common.nio.Buffers;
import com.jogamp.opengl.GL;
import com.jogamp.opengl.GL2;
import com.jogamp.opengl.util.GLBuffers;
import com.jogamp.opengl.util.texture.Texture;
import com.jogamp.opengl.util.texture.awt.AWTTextureIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.meteoinfo.chart.graphic.PolygonGraphic;
import org.meteoinfo.chart.graphic.PolygonGraphicCollection;
import org.meteoinfo.chart.graphic.PolygonalGraphic;
import org.meteoinfo.chart.jogl.Program;
import org.meteoinfo.chart.jogl.Transform;
import org.meteoinfo.chart.jogl.Utils;
import org.meteoinfo.geometry.Coordinate;
import org.meteoinfo.geometry.LinearRing;
import org.meteoinfo.geometry.MultiPolygon;
import org.meteoinfo.geometry.Polygon;
import org.meteoinfo.geometry.legend.HatchStyle;
import org.meteoinfo.geometry.legend.PolygonBreak;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure Cartesian polygon renderer with VBO caching.
 * Performs EarCut tessellation only (no spherical subdivision).
 * Vertices are used as-is in 3D Euclidean space.
 */
public class PolygonRender extends JOGLGraphicRender {

    private PolygonalGraphic polygonGraphic;
    private IntBuffer vbo;
    private Program program;
    private float[] vertexPosition;
    private float[] lineVertex;
    private List<Integer> linePointNumbers;
    private int sizePosition;
    private int sizeNormal;
    private int sizeColor;
    private int sizeLineVertex;
    //Hatch pattern textures keyed by style/size/line width
    private final java.util.Map<String, com.jogamp.opengl.util.texture.Texture> hatchTextures
            = new java.util.HashMap<>();

    /**
     * Constructor
     *
     * @param gl The JOGL GL2 object
     */
    public PolygonRender(GL2 gl) {
        super(gl);

        useShader = false;
        if (useShader) {
            try {
                this.compileShaders();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        initVertexBuffer();
    }

    /**
     * Constructor
     *
     * @param gl The opengl pipeline
     * @param polygonGraphic The PolygonGraphic
     */
    public PolygonRender(GL2 gl, PolygonalGraphic polygonGraphic) {
        this(gl);

        this.polygonGraphic = polygonGraphic;
        this.lineVertex = polygonGraphic.getLineVertex();
        this.linePointNumbers = polygonGraphic.getLinePointNumbers();
        this.setBufferData();
    }

    private void initVertexBuffer() {
        vbo = GLBuffers.newDirectIntBuffer(2);
    }

    /**
     * Transform vertices from data coordinates to normalized device
     * coordinates, so logarithmic axes are applied like in the point and line
     * renderers.
     *
     * @param src Source vertices (x, y, z triples)
     * @return Transformed vertices
     */
    private float[] transformVertices(float[] src) {
        if (src == null) {
            return null;
        }
        float[] dst = new float[src.length];
        for (int i = 0; i + 2 < src.length; i += 3) {
            Vector3f v = this.transform.transform(src[i], src[i + 1], src[i + 2]);
            dst[i] = v.x;
            dst[i + 1] = v.y;
            dst[i + 2] = v.z;
        }
        return dst;
    }

    private void setBufferData() {
        float[] fillVertex = this.polygonGraphic.getVertexPosition();
        float[] outlineVertex = lineVertex;
        if (this.transform != null) {
            fillVertex = this.transformVertices(fillVertex);
            outlineVertex = this.transformVertices(outlineVertex);
        }
        FloatBuffer lineBuffer = GLBuffers.newDirectFloatBuffer(outlineVertex);
        sizeLineVertex = lineBuffer.capacity() * Float.BYTES;
        if (polygonGraphic.isFill()) {
            if (vertexPosition == null) {
                vertexPosition = fillVertex;
            } else {
                vertexPosition = fillVertex;
            }
            FloatBuffer vertexBuffer = GLBuffers.newDirectFloatBuffer(vertexPosition);
            if (polygonGraphic.getVertexNormal() == null) {
                polygonGraphic.calculateNormalVectors(vertexPosition);
            }
            FloatBuffer normalBuffer = GLBuffers.newDirectFloatBuffer(polygonGraphic.getVertexNormal());
            FloatBuffer colorBuffer = GLBuffers.newDirectFloatBuffer(polygonGraphic.getVertexColor());
            sizePosition = vertexBuffer.capacity() * Float.BYTES;
            sizeNormal = normalBuffer.capacity() * Float.BYTES;
            sizeColor = colorBuffer.capacity() * Float.BYTES;

            gl.glGenBuffers(2, vbo);
            gl.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo.get(0));
            gl.glBufferData(GL.GL_ARRAY_BUFFER, sizePosition + sizeNormal + sizeColor + sizeLineVertex, null, GL.GL_STATIC_DRAW);
            gl.glBufferSubData(GL.GL_ARRAY_BUFFER, 0, sizePosition, vertexBuffer);
            gl.glBufferSubData(GL.GL_ARRAY_BUFFER, sizePosition, sizeNormal, normalBuffer);
            gl.glBufferSubData(GL.GL_ARRAY_BUFFER, sizePosition + sizeNormal, sizeColor, colorBuffer);
            gl.glBufferSubData(GL.GL_ARRAY_BUFFER, sizePosition + sizeNormal + sizeColor, sizeLineVertex, lineBuffer);

            IntBuffer indexBuffer = GLBuffers.newDirectIntBuffer(polygonGraphic.getVertexIndices());
            gl.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, vbo.get(1));
            gl.glBufferData(GL.GL_ELEMENT_ARRAY_BUFFER, indexBuffer.capacity() * Integer.BYTES, indexBuffer, GL.GL_STATIC_DRAW);
            gl.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, 0);
        } else {
            gl.glGenBuffers(1, vbo);
            gl.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo.get(0));
            gl.glBufferData(GL.GL_ARRAY_BUFFER, sizeLineVertex, null, GL.GL_STATIC_DRAW);
            gl.glBufferSubData(GL.GL_ARRAY_BUFFER, 0, sizeLineVertex, lineBuffer);
        }
        gl.glBindBuffer(GL.GL_ARRAY_BUFFER, 0);
    }

    @Override
    public void setTransform(Transform transform, boolean alwaysUpdateBuffers) {
        boolean updateBuffer = true;
        if (!alwaysUpdateBuffers && this.transform != null && this.transform.equals(transform))
            updateBuffer = false;

        super.setTransform((Transform) transform.clone());

        if (updateBuffer) {
            setBufferData();
        }
    }

    void compileShaders() throws Exception {
        String vertexShaderCode = Utils.loadResource("/shaders/mesh/vertex.vert");
        String fragmentShaderCode = Utils.loadResource("/shaders/mesh/mesh.frag");
        program = new Program("mesh", vertexShaderCode, fragmentShaderCode);
    }

    /**
     * Update shaders
     */
    public void updateShaders() {
        if (program == null) {
            try {
                compileShaders();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    void setUniforms() {
        program.allocateUniform(gl, "matrixModelViewProjection", (gl2, loc) -> {
            gl2.glUniformMatrix4fv(loc, 1, false, this.viewProjMatrix.get(Buffers.newDirectFloatBuffer(16)));
        });
        program.allocateUniform(gl, "matrixModelView", (gl2, loc) -> {
            gl2.glUniformMatrix4fv(loc, 1, false, toMatrix(this.mvmatrix).get(Buffers.newDirectFloatBuffer(16)));
        });
        Matrix4f matrixNormal = toMatrix(this.mvmatrix);
        matrixNormal.setColumn(3, new Vector4f(0,0,0,1));
        program.allocateUniform(gl, "matrixNormal", (gl2, loc) -> {
            gl2.glUniformMatrix4fv(loc, 1, false, matrixNormal.get(Buffers.newDirectFloatBuffer(16)));
        });
        float[] rgba = polygonGraphic.getLegendBreak().getColor().getRGBComponents(null);
        program.allocateUniform(gl, "color", (gl2, loc) -> {
            gl2.glUniform4fv(loc, 1, rgba, 0);
        });
        program.allocateUniform(gl, "lightPosition", (gl2, loc) -> {
            gl2.glUniform4fv(loc, 1, lighting.getPosition(), 0);
        });
        program.allocateUniform(gl, "lightAmbient", (gl2, loc) -> {
            gl2.glUniform4fv(loc, 1, lighting.getAmbient(), 0);
        });
        program.allocateUniform(gl, "lightDiffuse", (gl2, loc) -> {
            gl2.glUniform4fv(loc, 1, lighting.getDiffuse(), 0);
        });
        program.allocateUniform(gl, "lightSpecular", (gl2, loc) -> {
            gl2.glUniform4fv(loc, 1, lighting.getSpecular(), 0);
        });

        program.setUniforms(gl);
    }

    @Override
    public void draw() {

        if (!useShader) {
            // Vertices are stored in normalized device coordinates, so only the
            // camera rotation is applied here.
            gl.glPushMatrix();
            FloatBuffer fb = Buffers.newDirectFloatBuffer(16);
            gl.glLoadMatrixf(this.modelViewMatrixR.get(fb));
        }

        if (useShader) {
            program.use(gl);
            setUniforms();

            int attribVertexPosition = gl.glGetAttribLocation(program.getProgramId(), "vertexPosition");
            int attribVertexNormal = gl.glGetAttribLocation(program.getProgramId(), "vertexNormal");

            gl.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo.get(0));

            gl.glEnableVertexAttribArray(attribVertexPosition);
            gl.glEnableVertexAttribArray(attribVertexNormal);

            gl.glVertexAttribPointer(attribVertexPosition, 3, GL.GL_FLOAT, false, 0, 0);
            gl.glVertexAttribPointer(attribVertexNormal, 3, GL.GL_FLOAT, false, 0, vertexPosition.length * Float.BYTES);

            gl.glDrawArrays(GL.GL_TRIANGLES, 0, polygonGraphic.getVertexNumber());

            gl.glDisableVertexAttribArray(attribVertexPosition);
            gl.glDisableVertexAttribArray(attribVertexNormal);

            gl.glBindBuffer(GL.GL_ARRAY_BUFFER, 0);

            gl.glUseProgram(0);
        } else {
            gl.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo.get(0));
            if (this.polygonGraphic.isFill()) {
                gl.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, vbo.get(1));
            }

            if (polygonGraphic.isFill()) {
                // enable vertex arrays
                gl.glEnableClientState(GL2.GL_NORMAL_ARRAY);
                gl.glEnableClientState(GL2.GL_VERTEX_ARRAY);
                gl.glNormalPointer(GL.GL_FLOAT, 0, sizePosition);
                gl.glVertexPointer(3, GL.GL_FLOAT, 0, 0);
                gl.glEnableClientState(GL2.GL_COLOR_ARRAY);
                gl.glColorPointer(4, GL.GL_FLOAT, 0, sizePosition + sizeNormal);

                gl.glEnable(GL2.GL_POLYGON_OFFSET_FILL);
                gl.glPolygonOffset(1.0f, 1.0f);
                PolygonBreak hb = (PolygonBreak) polygonGraphic.getLegendBreak();
                if (hb.isUsingHatchStyle()) {
                    //Hatch style: the face is the background color plus the
                    //hatch lines instead of the solid face color.
                    this.drawHatch(gl, hb);
                } else if (polygonGraphic.isFaceInterp()) {
                    gl.glDrawElements(GL2.GL_TRIANGLES, polygonGraphic.getVertexIndices().length, GL.GL_UNSIGNED_INT, 0);
                } else {
                    gl.glShadeModel(GL2.GL_FLAT);
                    gl.glDrawElements(GL2.GL_TRIANGLES, polygonGraphic.getVertexIndices().length, GL.GL_UNSIGNED_INT, 0);
                    gl.glShadeModel(GL2.GL_SMOOTH);
                }
            }
            if (polygonGraphic.isDrawOutline()) {
                gl.glEnableClientState(GL2.GL_VERTEX_ARRAY);
                int offset = polygonGraphic.isFill() ? sizePosition + sizeNormal + sizeColor : 0;
                gl.glVertexPointer(3, GL.GL_FLOAT, 0, offset);
                boolean lightEnabled = this.lighting.isEnable();
                if (lightEnabled) {
                    this.lighting.stop(gl);
                }
                PolygonBreak pb = (PolygonBreak) polygonGraphic.getLegendBreak();
                gl.glLineWidth(pb.getOutlineSize() * this.dpiScale);
                gl.glDisableClientState(GL2.GL_COLOR_ARRAY);
                float[] rgba = pb.getOutlineColor().getRGBComponents(null);
                gl.glColor4fv(rgba, 0);
                int sIdx = 0;
                for (int np : linePointNumbers) {
                    gl.glDrawArrays(GL.GL_LINE_STRIP, sIdx, np);
                    sIdx += np;
                }
                if (lightEnabled) {
                    this.lighting.start(gl);
                }
            }

            gl.glDisableClientState(GL2.GL_NORMAL_ARRAY);
            gl.glDisableClientState(GL2.GL_VERTEX_ARRAY);
            gl.glDisableClientState(GL2.GL_COLOR_ARRAY);

            gl.glBindBuffer(GL.GL_ARRAY_BUFFER, 0);
            gl.glBindBuffer(GL.GL_ELEMENT_ARRAY_BUFFER, 0);
        }

        if (!useShader) {
            gl.glPopMatrix();
        }
    }

    /**
     * Draw the hatch fill of a polygon: the background color followed by the
     * hatch lines. The lines are drawn with a small repeating texture in screen
     * space, so the pattern keeps a constant size at any zoom level and angle.
     *
     * @param gl OpenGL pipeline
     * @param pb Polygon break
     */
    private void drawHatch(GL2 gl, PolygonBreak pb) {
        if (this.vertexPosition == null) {
            return;
        }
        int[] indices = this.polygonGraphic.getVertexIndices();
        if (indices == null || indices.length == 0) {
            return;
        }
        int period = Math.max(2, Math.round(pb.getStyleSize() * this.dpiScale));
        Texture texture = this.getHatchTexture(gl, pb, period);
        if (texture == null) {
            return;
        }

        //Texture coordinates from the projected screen positions
        int vn = this.vertexPosition.length / 3;
        float[] tc = new float[vn * 2];
        Matrix4f mvp = new Matrix4f(this.projectionMatrix).mul(this.modelViewMatrixR);
        Vector4f p = new Vector4f();
        float tile = 4.0f * period;
        for (int i = 0; i < vn; i++) {
            p.set(this.vertexPosition[i * 3], this.vertexPosition[i * 3 + 1],
                    this.vertexPosition[i * 3 + 2], 1.0f);
            mvp.transform(p);
            float w = p.w == 0 ? 1.0f : p.w;
            float sx = this.viewport[0] + (p.x / w + 1.0f) * 0.5f * this.viewport[2];
            float sy = this.viewport[1] + (p.y / w + 1.0f) * 0.5f * this.viewport[3];
            tc[i * 2] = sx / tile;
            tc[i * 2 + 1] = sy / tile;
        }
        FloatBuffer texCoords = GLBuffers.newDirectFloatBuffer(tc);
        FloatBuffer vertices = GLBuffers.newDirectFloatBuffer(this.vertexPosition);

        boolean blendEnabled = gl.glIsEnabled(GL.GL_BLEND);
        boolean lightingEnabled = gl.glIsEnabled(GL2.GL_LIGHTING);
        if (lightingEnabled) {
            gl.glDisable(GL2.GL_LIGHTING);
        }
        gl.glDisableClientState(GL2.GL_NORMAL_ARRAY);
        gl.glDisableClientState(GL2.GL_COLOR_ARRAY);
        //Use client arrays: with a bound array buffer the texture coordinate
        //pointer would be treated as an offset into the VBO.
        gl.glBindBuffer(GL.GL_ARRAY_BUFFER, 0);
        gl.glEnableClientState(GL2.GL_VERTEX_ARRAY);
        gl.glVertexPointer(3, GL.GL_FLOAT, 0, vertices);
        gl.glEnable(GL.GL_BLEND);
        gl.glBlendFunc(GL.GL_SRC_ALPHA, GL.GL_ONE_MINUS_SRC_ALPHA);

        //Background color
        java.awt.Color back = pb.getBackColor();
        if (back != null && back.getAlpha() > 0) {
            gl.glColor4f(back.getRed() / 255.0f, back.getGreen() / 255.0f,
                    back.getBlue() / 255.0f, back.getAlpha() / 255.0f);
            gl.glDrawElements(GL2.GL_TRIANGLES, indices.length, GL.GL_UNSIGNED_INT, 0);
        }

        //Hatch lines
        java.awt.Color color = pb.getColor();
        gl.glEnable(GL2.GL_TEXTURE_2D);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, texture.getTextureObject(gl));
        gl.glTexEnvi(GL2.GL_TEXTURE_ENV, GL2.GL_TEXTURE_ENV_MODE, GL2.GL_MODULATE);
        gl.glEnableClientState(GL2.GL_TEXTURE_COORD_ARRAY);
        gl.glTexCoordPointer(2, GL.GL_FLOAT, 0, texCoords);
        gl.glColor4f(color.getRed() / 255.0f, color.getGreen() / 255.0f,
                color.getBlue() / 255.0f, 1.0f);
        gl.glDrawElements(GL2.GL_TRIANGLES, indices.length, GL.GL_UNSIGNED_INT, 0);
        gl.glDisableClientState(GL2.GL_TEXTURE_COORD_ARRAY);
        gl.glDisable(GL2.GL_TEXTURE_2D);

        if (!blendEnabled) {
            gl.glDisable(GL.GL_BLEND);
        }
        if (lightingEnabled) {
            gl.glEnable(GL2.GL_LIGHTING);
        }
        //Restore the VBO binding used by the outline drawing
        gl.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo.get(0));
    }

    /**
     * Get (and cache) the hatch pattern texture of a polygon break.
     *
     * @param gl OpenGL pipeline
     * @param pb Polygon break
     * @param period Hatch spacing in screen pixels
     * @return Texture or null
     */
    private Texture getHatchTexture(GL2 gl, PolygonBreak pb, int period) {
        String key = pb.getStyle().name() + "_" + period + "_" + pb.getStyleLineWidth();
        Texture texture = this.hatchTextures.get(key);
        if (texture != null) {
            return texture;
        }

        int size = 128;
        int step = size / 4;
        float texelPx = (4.0f * period) / size;
        float lineWidth = Math.max(1.0f, pb.getStyleLineWidth() * this.dpiScale / texelPx);
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(java.awt.Color.WHITE);
        g.setStroke(new BasicStroke(lineWidth));
        switch (pb.getStyle()) {
            case HORIZONTAL:
                for (int y = 0; y <= size; y += step) {
                    g.drawLine(0, y, size, y);
                }
                break;
            case VERTICAL:
                for (int x = 0; x <= size; x += step) {
                    g.drawLine(x, 0, x, size);
                }
                break;
            case CROSS:
                for (int y = 0; y <= size; y += step) {
                    g.drawLine(0, y, size, y);
                }
                for (int x = 0; x <= size; x += step) {
                    g.drawLine(x, 0, x, size);
                }
                break;
            case FORWARD_DIAGONAL:
                //'\' - top-left to bottom-right on screen (the texture image y
                //axis is flipped when it is uploaded, so the lines are drawn
                //the opposite way in the AWT image)
                for (int k = 0; k <= 2 * size; k += step) {
                    g.drawLine(0, k, size, k - size);
                }
                break;
            case BACKWARD_DIAGONAL:
                //'/' - bottom-left to top-right on screen
                for (int k = -size; k <= size; k += step) {
                    g.drawLine(0, k, size, k + size);
                }
                break;
            case DIAGONAL_CROSS:
                for (int k = -size; k <= size; k += step) {
                    g.drawLine(0, k, size, k + size);
                }
                for (int k = 0; k <= 2 * size; k += step) {
                    g.drawLine(0, k, size, k - size);
                }
                break;
            case DOT:
                float r = Math.max(1.0f, lineWidth * 0.5f);
                for (int y = 0; y <= size; y += step) {
                    for (int x = 0; x <= size; x += step) {
                        g.fillOval(Math.round(x - r), Math.round(y - r),
                                Math.round(r * 2), Math.round(r * 2));
                    }
                }
                break;
            default:
                break;
        }
        g.dispose();

        texture = AWTTextureIO.newTexture(gl.getGLProfile(), image, true);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, texture.getTextureObject(gl));
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_WRAP_S, GL2.GL_REPEAT);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_WRAP_T, GL2.GL_REPEAT);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, GL2.GL_LINEAR);
        gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MAG_FILTER, GL2.GL_LINEAR);
        this.hatchTextures.put(key, texture);
        return texture;
    }
}