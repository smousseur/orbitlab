package com.smousseur.orbitlab.engine.scene.hover;

import com.jme3.math.Matrix4f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Geometry;
import com.jme3.scene.VertexBuffer;
import com.smousseur.orbitlab.engine.scene.RibbonMeshBuilder;
import java.nio.FloatBuffer;

/**
 * Finds the part of a ribbon — a planet's orbit or a mission's trace — that passes by the cursor,
 * and projects that part alone.
 *
 * <p>Ten orbits and the traces of a few missions add up to some hundred thousand points, all read
 * every frame, while next to none of their segments is within reach. Four planes through the camera
 * bound the square of the margin around the cursor, and a segment whose two ends lie on the outer
 * side of one of them passes beside it. The scan walks along the ribbon against the one plane its
 * last point is beyond, a single dot product a point, until a point comes back over it: only there
 * are the four planes looked at again. <b>Nothing is lost by it</b> — the distance to what is kept
 * is the distance to the whole ribbon, and a segment going from one side of the cursor to the other
 * between two points is kept.
 *
 * <p><b>Projected by hand rather than through {@link Camera#getScreenCoordinates}.</b> That method
 * divides by a negative {@code w} for a point behind the camera and returns it mirrored onto the
 * screen, and the depth it returns alongside cannot always tell — it rounds back to exactly 1 for
 * distant points once the near plane is small. Here {@code w}, which is the view-space depth for a
 * perspective camera, is compared to both planes: a segment that crosses one is cut there, as it is
 * drawn. The far plane is not a formality: zoomed onto the inner planets, the far side of Pluto's
 * ring lies beyond it and still projects inside the screen.
 *
 * <p>The buffer of a ribbon holds every point twice, one vertex per edge of the band, and only the
 * vertex shader pushes the two apart; one vertex in {@value RibbonMeshBuilder#VERTICES_PER_POINT}
 * is read. A closed ring ends on a seam pair that repeats its first point, so the last point read
 * closes the ring — and it is always read, whatever the stride.
 *
 * <p>Holds what one scan needs, and is reused by the next. Render thread only.
 */
final class RibbonScan {

  private static final int COORDINATES_PER_POINT = 3 * RibbonMeshBuilder.VERTICES_PER_POINT;

  /** The four planes: beyond the right, the left, the top and the bottom of the square. */
  private static final int PLANES = 4;

  /** Kept a little beyond the margin, so that no rounding drops a segment lying right on it. */
  private static final float SLACK_PX = 0.5f;

  private final Matrix4f world = new Matrix4f();
  private final Matrix4f clip = new Matrix4f();

  /** The four coefficients of each plane, positive on its outer side. */
  private final float[] planes = new float[PLANES * 4];

  /** What takes a point to its place from the cursor, in pixels multiplied by its depth. */
  private final float[] toX = new float[4];

  private final float[] toY = new float[4];

  /** What takes a point to its depth. */
  private final float[] toDepth = new float[4];

  private FloatBuffer positions;

  /** The points read: one in {@code stride} up to the last, which is always read. */
  private int stride;

  private int lastPoint;
  private int samples;

  private float cursorX;
  private float cursorY;
  private float margin;
  private float near;
  private float far;

  /**
   * Sets where the next ribbons are looked for.
   *
   * @param x horizontal cursor position, in pixels
   * @param y vertical cursor position, in pixels, from the bottom of the screen
   * @param marginPx how far from the cursor a ribbon is kept, in pixels
   */
  void lookAround(float x, float y, float marginPx) {
    cursorX = x;
    cursorY = y;
    margin = marginPx + SLACK_PX;
  }

  /**
   * Projects what passes by the cursor.
   *
   * @param camera the camera the ribbon is drawn with, a perspective one
   * @param ribbon the ribbon
   * @param stride read one point in {@code stride}; 1 reads them all
   * @param kept what receives it, emptied first; left empty by a ribbon that passes elsewhere
   */
  void scan(Camera camera, Geometry ribbon, int stride, ProjectedOrbit kept) {
    kept.reset();
    lastPoint = ribbon.getMesh().getVertexCount() / RibbonMeshBuilder.VERTICES_PER_POINT - 1;
    if (lastPoint < 1) {
      return;
    }
    this.stride = stride;
    samples = (lastPoint + stride - 1) / stride + 1;
    positions = (FloatBuffer) ribbon.getMesh().getBuffer(VertexBuffer.Type.Position).getData();
    aimAt(camera, ribbon);

    int beyond = planesBeyond(0);
    int joined = -1;
    int i = 1;
    while (i < samples) {
      if (beyond != 0) {
        int back = walkBeyond(Integer.numberOfTrailingZeros(beyond), i);
        if (back == samples) {
          return;
        }
        if (back > i) {
          i = back;
          beyond = planesBeyond(i - 1);
        }
      }
      int next = planesBeyond(i);
      if ((beyond & next) == 0) {
        joined = keep(kept, i, joined);
      }
      beyond = next;
      i++;
    }
  }

  /** The first sample from {@code from} on that is not beyond a plane, or their number. */
  private int walkBeyond(int plane, int from) {
    FloatBuffer places = positions;
    float a = planes[plane * 4];
    float b = planes[plane * 4 + 1];
    float c = planes[plane * 4 + 2];
    float d = planes[plane * 4 + 3];
    int step = stride * COORDINATES_PER_POINT;
    int beforeLast = samples - 1;
    int offset = from * step;
    for (int i = from; i < beforeLast; i++) {
      if (!(a * places.get(offset) + b * places.get(offset + 1) + c * places.get(offset + 2) + d
          > 0f)) {
        return i;
      }
      offset += step;
    }
    return apply(planes, plane * 4, beforeLast) > 0f ? samples : beforeLast;
  }

  /** The planes a sample is beyond, one bit each. */
  private int planesBeyond(int sample) {
    int beyond = 0;
    for (int plane = 0; plane < PLANES; plane++) {
      if (apply(planes, plane * 4, sample) > 0f) {
        beyond |= 1 << plane;
      }
    }
    return beyond;
  }

  /**
   * Keeps what is drawn of the segment that ends at a sample, joined to the previous one when it
   * goes on from it.
   *
   * @return the sample the next segment may go on from, or -1 when this one was cut before its end
   */
  private int keep(ProjectedOrbit kept, int end, int joined) {
    int start = end - 1;
    float startDepth = apply(toDepth, 0, start);
    float endDepth = apply(toDepth, 0, end);
    float from = lost(startDepth, endDepth);
    float to = 1f - lost(endDepth, startDepth);
    if (from >= to) {
      return -1;
    }
    kept.makeRoomFor(3);
    if (joined != start) {
      kept.add(Float.NaN, Float.NaN, Float.NaN);
      addAt(kept, start, end, startDepth, endDepth, from);
    }
    addAt(kept, start, end, startDepth, endDepth, to);
    return to < 1f ? -1 : end;
  }

  /** How much of a segment, from 0 to 1, the near and far planes cut from its first end. */
  private float lost(float fromDepth, float toDepth) {
    if (fromDepth >= near && fromDepth <= far) {
      return 0f;
    }
    float plane = fromDepth < near ? near : far;
    float lost = (plane - fromDepth) / (toDepth - fromDepth);
    return lost >= 0f && lost <= 1f ? lost : 1f;
  }

  private void addAt(
      ProjectedOrbit kept, int start, int end, float startDepth, float endDepth, float t) {
    float depth = between(startDepth, endDepth, t);
    kept.add(
        cursorX + between(apply(toX, 0, start), apply(toX, 0, end), t) / depth,
        cursorY + between(apply(toY, 0, start), apply(toY, 0, end), t) / depth,
        depth);
  }

  private static float between(float from, float to, float t) {
    return from + t * (to - from);
  }

  private float apply(float[] row, int first, int sample) {
    int offset = Math.min(sample * stride, lastPoint) * COORDINATES_PER_POINT;
    return row[first] * positions.get(offset)
        + row[first + 1] * positions.get(offset + 1)
        + row[first + 2] * positions.get(offset + 2)
        + row[first + 3];
  }

  private void aimAt(Camera camera, Geometry ribbon) {
    near = camera.getFrustumNear();
    far = camera.getFrustumFar();
    ribbon.getWorldTransform().toTransformMatrix(world);
    camera.getViewProjectionMatrix().mult(world, clip);
    float halfWidth =
        (camera.getViewPortRight() - camera.getViewPortLeft()) / 2f * camera.getWidth();
    float halfHeight =
        (camera.getViewPortTop() - camera.getViewPortBottom()) / 2f * camera.getHeight();
    float middleX = camera.getViewPortLeft() * camera.getWidth() + halfWidth - cursorX;
    float middleY = camera.getViewPortBottom() * camera.getHeight() + halfHeight - cursorY;
    for (int i = 0; i < 4; i++) {
      toDepth[i] = clip.get(3, i);
      toX[i] = halfWidth * clip.get(0, i) + middleX * toDepth[i];
      toY[i] = halfHeight * clip.get(1, i) + middleY * toDepth[i];
      planes[i] = toX[i] - margin * toDepth[i];
      planes[4 + i] = -toX[i] - margin * toDepth[i];
      planes[8 + i] = toY[i] - margin * toDepth[i];
      planes[12 + i] = -toY[i] - margin * toDepth[i];
    }
  }
}
