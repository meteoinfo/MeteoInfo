 /* Copyright 2012 Yaqiang Wang,
 * yaqiang.wang@gmail.com
 * 
 * This library is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation; either version 2.1 of the License, or (at
 * your option) any later version.
 * 
 * This library is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU Lesser
 * General Public License for more details.
 */
package org.meteoinfo.chart.graphic;

 import org.meteoinfo.chart.Artist;
 import org.meteoinfo.chart.transform.Transform;
 import org.meteoinfo.geometry.*;
 import org.meteoinfo.geometry.Point;
 import org.meteoinfo.geometry.legend.*;
 import org.meteoinfo.common.colors.ColorUtil;
 import org.meteoinfo.geometry.special.*;
 import org.meteoinfo.geometry.Polygon;
 import org.w3c.dom.*;

 import java.awt.*;
 import java.awt.geom.GeneralPath;
 import java.util.ArrayList;
 import java.util.List;

 /**
  * Graphic class
  *
  * @author Yaqiang Wang
  */
 public class Graphic extends Artist {
     // <editor-fold desc="Variables">

     protected Geometry geometry;
     protected ColorBreak legendBreak;
     protected GeneralPath clipPath;
     protected Graphic clipGraphic;
     protected Transform transform;
     private ResizeAbility _resizeAbility = ResizeAbility.RESIZE_ALL;
     protected int handle;
     //Whether this graphic is excluded from the automatic axes display range
     //(xlim/ylim). Map layers from geoshow set it so they do not expand the
     //range of a data plot; an axes containing only such graphics still fits
     //its content.
     protected boolean ignoreExtent = false;
     /**
      * Whether the graphic data changed since it was last uploaded to a
      * renderer. OpenGL renderers keep their vertex data in VBOs and rebuild
      * them only when the transform changes, so a graphic whose data is edited
      * in place (an animation) has to report the change here.
      */
     protected volatile boolean updated = true;
     // </editor-fold>
     // <editor-fold desc="Constructor">

     /**
      * Constructor
      */
     public Graphic() {
     }

     /**
      * Constructor
      *
      * @param geometry a geometry
      * @param legend a legend
      */
     public Graphic(Geometry geometry, ColorBreak legend) {
         this.geometry = geometry;
         this.legendBreak = legend;
         updateResizeAbility();
     }

     /**
      * Factory graphic
      * @param geometry The geometry
      * @param legend The legend
      * @return
      */
     public static Graphic factory(Geometry geometry, ColorBreak legend) {
         switch (geometry.getGeometryType()) {
             case POLYGON:
                 return new PolygonGraphic((Polygon) geometry, (PolygonBreak) legend);
             case MULTI_POLYGON:
                 return new MultiPolygonGraphic((MultiPolygon) geometry, (PolygonBreak) legend);
             case LINESTRING:
                 return new LineGraphic((LineString) geometry, (PolylineBreak) legend);
             case MULTI_LINESTRING:
                 return new MultiLineGraphic((MultiLineString) geometry, (PolylineBreak) legend);
             case POINT:
                 return new PointGraphic((Point) geometry, (PointBreak) legend);
             default:
                 return new Graphic(geometry, legend);
         }
     }
     // </editor-fold>
     // <editor-fold desc="Get Set Methods">

     /**
      * Get shape
      *
      * @return Shape
      */
     public Geometry getGeometry() {
         return geometry;
     }

     /**
      * Set shape
      *
      * @param aShape a shape
      */
     public void setGeometry(Geometry aShape) {
         geometry = aShape;
         this.updated = true;
         updateResizeAbility();
     }

     /**
      * Whether the graphic data changed since it was last uploaded to a
      * renderer.
      *
      * @return Updated or not
      */
     public boolean isUpdated() {
         return this.updated;
     }

     /**
      * Set whether the graphic data changed since it was last uploaded.
      *
      * @param value Updated or not
      */
     public void setUpdated(boolean value) {
         this.updated = value;
     }

     /**
      * Test if is empty graphic
      *
      * @return Empty or not
      */
     public boolean isEmpty() {
         return geometry == null || geometry.isEmpty();
     }

     /**
      * Get legend
      *
      * @return Legend
      */
     public ColorBreak getLegendBreak() {
         return legendBreak;
     }

     /**
      * Set legend
      * @param legendBreak Legend
      */
     public void setLegendBreak(ColorBreak legendBreak) {
         this.legendBreak = legendBreak;
         updateResizeAbility();
     }

     /**
      * Get legend breaks
      * @return Legend breaks
      */
     public List<? extends ColorBreak> getLegendBreaks() {
         List<ColorBreak> legendBreaks = new ArrayList<>();
         legendBreaks.add(legendBreak);
         return legendBreaks;
     }

     /**
      * Get transform
      * @return Transform
      */
     public Transform getTransform() {
         return this.transform;
     }

     /**
      * Set transform
      * @param value Transform
      */
     public void setTransform(Transform value) {
         this.transform = value;
     }

     /**
      * Get clip path
      * @return Clip path
      */
     public GeneralPath getClipPath() {
         return clipPath;
     }

     /**
      * Has clip path or not
      * @return Has clip path or not
      */
     public boolean isClip(){
         return this.clipGraphic != null;
     }

     /**
      * Set clip path
      * @param clipPath Clip path
      */
     public void setClipPath(GeneralPath clipPath) {
         this.clipPath = clipPath;
     }

     /**
      * Set clip path
      * @param graphic Clip path
      */
     public void setClipPath(Graphic graphic) {
         if (graphic.getShapeType().isPolygon()) {
             if (graphic.isCollection()) {
                 this.clipPath = new GeneralPath();
                 for (MultiPolygon aPGS : (List<MultiPolygon>) ((GraphicCollection) graphic).getShapes()) {
                     for (Polygon aPolygon : aPGS.getPolygons()) {
                         GeneralPath aPath = new GeneralPath();
                         Coordinate wPoint;
                         double[] sXY;
                         for (int i = 0; i < aPolygon.getOutLine().size(); i++) {
                             wPoint = aPolygon.getOutLine().get(i);
                             if (i == 0) {
                                 aPath.moveTo(wPoint.x, wPoint.y);
                             } else {
                                 aPath.lineTo(wPoint.x, wPoint.y);
                             }
                         }
                         this.clipPath.append(aPath, false);
                     }
                 }
             } else {
                 this.clipPath = new GeneralPath();
                 for (Polygon aPolygon : ((MultiPolygon) graphic.getGeometry()).getPolygons()) {
                     GeneralPath aPath = new GeneralPath();
                     Coordinate wPoint;
                     double[] sXY;
                     for (int i = 0; i < aPolygon.getOutLine().size(); i++) {
                         wPoint = aPolygon.getOutLine().get(i);
                         if (i == 0) {
                             aPath.moveTo(wPoint.x, wPoint.y);
                         } else {
                             aPath.lineTo(wPoint.x, wPoint.y);
                         }
                     }
                     this.clipPath.append(aPath, false);
                 }
             }
         }
     }

     /**
      * Get clip graphic
      * @return Clip graphic
      */
     public Graphic getClipGraphic() {
         return this.clipGraphic;
     }

     /**
      * Set clip graphic
      * @param graphic Clip graphic
      */
     public void setClipGraphic(Graphic graphic) {
         this.clipGraphic = graphic;
     }

     /**
      * Get resize ability
      *
      * @return Resize ability
      */
     public ResizeAbility getResizeAbility() {
         return _resizeAbility;
     }

     /**
      * Get handle
      * @return Handle
      */
     public int getHandle() {
         return this.handle;
     }

     /**
      * Set handle
      * @param value Handle
      */
     public void setHandle(int value) {
         this.handle = value;
     }

     /**
      * Get extent
      *
      * @return The extent
      */
     public Extent getExtent() {
         return this.geometry.getExtent();
     }

     /**
      * Whether this graphic is planar.  A planar graphic has no Z extent: the
      * extent is either a 2-D extent (NaN Z) or all vertices share one Z value.
      *
      * @return {@code true} for a 2-D/planar graphic
      */
     public boolean is2D() {
         if (geometry == null) {
             return true;
         }
         Extent extent = getExtent();
         if (extent == null) {
             return true;
         }
         if (extent.is2D()) {
             return true;
         }
         return Math.abs(extent.getZLength()) < 1.0e-12;
     }

     /**
      * Whether this graphic is three dimensional.
      *
      * @return {@code true} for a non-planar graphic
      */
     public boolean is3D() {
         return !is2D();
     }

     /**
      * Set extent
      * @param value The extent
      */
     public void setExtent(Extent value){
         this.geometry.setExtent(value);
     }

     /**
      * Whether this graphic is ignored when the axes automatic display range
      * is computed. Ignored graphics only define the range when all graphics
      * of the axes are ignored (for example an axes showing only a map layer).
      *
      * @return True if the graphic does not contribute to the auto range
      */
     public boolean isIgnoreExtent() {
         return this.ignoreExtent;
     }

     /**
      * Set whether this graphic is ignored when the axes automatic display
      * range is computed.
      *
      * @param value True to exclude the graphic from the auto range
      */
     public void setIgnoreExtent(boolean value) {
         this.ignoreExtent = value;
     }

     /**
      * Get is single legend or not
      * @return Boolean
      */
     public boolean isSingleLegend(){
         return true;
     }

     /**
      * Get if is GraphicCollection
      * @return Boolean
      */
     public boolean isCollection(){
         return false;
     }

     // </editor-fold>
     // <editor-fold desc="Methods">

     /**
      * Get shape type
      * @return The shape type
      */
     public GeometryType getShapeType(){
         return geometry.getGeometryType();
     }

     /**
      * Get graphics number
      * @return 1
      */
     public int getNumGraphics(){
         return 1;
     }

     /**
      * Get number points
      * @return Number points
      */
     public int getNumPoints() {
         return geometry.getNumPoints();
     }

     /**
      * Get Graphic by index
      * @param idx Index
      * @return Graphic
      */
     public Graphic getGraphicN(int idx){
         return this;
     }

     /**
      * Transform the graphic
      */
     public void doTransform() {
         if (this.transform != null && this.transform.isValid()) {
             this.transform.transform(this);
         }
     }

     private void updateResizeAbility() {
         if (geometry != null && legendBreak != null) {
             switch (geometry.getGeometryType()) {
                 case POINT:
                 case MULTI_POINT:
                     switch (legendBreak.getBreakType()) {
                         case POINT_BREAK:
                             _resizeAbility = ResizeAbility.SAME_WIDTH_HEIGHT;
                             break;
                         case LABEL_BREAK:
                         case CHART_BREAK:
                             _resizeAbility = ResizeAbility.NONE;
                             break;
                     }
                     break;
                 case CIRCLE:
                     _resizeAbility = ResizeAbility.SAME_WIDTH_HEIGHT;
                     break;
                 default:
                     _resizeAbility = ResizeAbility.RESIZE_ALL;
                     break;
             }
         }
     }

     /**
      * Vertice edited update
      *
      * @param vIdx Vertice index
      * @param newX New X
      * @param newY New Y
      */
     public void verticeMoveUpdate(int vIdx, double newX, double newY) {
         List<Coordinate> points = (List<Coordinate>) geometry.getCoordinates();
         switch (geometry.getGeometryType()){
             case POLYGON:
             case MULTI_POLYGON:
             case CURVE_POLYGON:
             case RECTANGLE:
                 int last = points.size() - 1;
                 if (vIdx == 0) {
                     if (points.get(0).x == points.get(last).x && points.get(0).y == points.get(last).y) {
                         points.get(last).x = newX;
                         points.get(last).y = newY;
                     }
                 } else if (vIdx == last){
                     if (points.get(0).x == points.get(last).x && points.get(0).y == points.get(last).y) {
                         points.get(0).x = newX;
                         points.get(0).y = newY;
                     }
                 }
                 break;
         }

         Coordinate aP = points.get(vIdx);
         aP.x = newX;
         aP.y = newY;
         //points.set(vIdx, aP);
         geometry.setCoordinates(points);
     }

     /**
      * Vertice edited update
      *
      * @param vIdx Vertice index
      * @param point The add vertice
      */
     public void verticeAddUpdate(int vIdx, Coordinate point) {
         List<Coordinate> points = geometry.getCoordinates();
         points.add(vIdx, point);
         geometry.setCoordinates(points);
     }

     /**
      * Vertice edited update
      *
      * @param vIdx Vertice index
      */
     public void verticeRemoveUpdate(int vIdx) {
         List<Coordinate> points = geometry.getCoordinates();
         points.remove(vIdx);
         geometry.setCoordinates(points);
     }

     /**
      * Export to XML document
      * @param doc XML document
      * @param parent Parent XML element
      */
     public void exportToXML(Document doc, Element parent) {
         Element graphic = doc.createElement("Graphic");
         addShape(doc, graphic, geometry);
         addLegend(doc, graphic, legendBreak, geometry.getGeometryType());

         parent.appendChild(graphic);
     }

     /**
      * Add shape to XML document
      * @param doc XML document
      * @param parent Parent XML element
      * @param aShape The shape
      */
     protected void addShape(Document doc, Element parent, Geometry aShape) {
         Element shape = doc.createElement("Shape");
         boolean hasAngle = aShape.getGeometryType() == GeometryType.ELLIPSE;

         //Add general attribute
         Attr shapeType = doc.createAttribute("ShapeType");
         Attr visible = doc.createAttribute("Visible");
         Attr selected = doc.createAttribute("Selected");

         //shapeType.InnerText = Enum.GetName(typeof(ShapeType), aShape.ShapeType);
         shapeType.setValue(aShape.getGeometryType().toString());
         visible.setValue(String.valueOf(aShape.isVisible()));
         selected.setValue(String.valueOf(aShape.isSelected()));

         shape.setAttributeNode(shapeType);
         shape.setAttributeNode(visible);
         shape.setAttributeNode(selected);

         if (hasAngle){
             Attr angle = doc.createAttribute("Angle");
             angle.setValue(String.valueOf(((Ellipse)aShape).getAngle()));
             shape.setAttributeNode(angle);
         }

         //Add points
         Element points = doc.createElement("Points");
         List<Coordinate> pointList = aShape.getCoordinates();
         for (Coordinate aPoint : pointList) {
             Element point = doc.createElement("Point");
             Attr x = doc.createAttribute("X");
             Attr y = doc.createAttribute("Y");
             x.setValue(String.valueOf(aPoint.x));
             y.setValue(String.valueOf(aPoint.y));
             point.setAttributeNode(x);
             point.setAttributeNode(y);

             points.appendChild(point);
         }

         shape.appendChild(points);

         parent.appendChild(shape);
     }

     /**
      * Add legend to XML document
      * @param doc XML document
      * @param parent Parent XML element
      * @param aLegend The legend
      * @param shapeType The shape type
      */
     protected void addLegend(Document doc, Element parent, ColorBreak aLegend, GeometryType shapeType) {
         Element legend = doc.createElement("Legend");
         Attr color = doc.createAttribute("Color");
         color.setValue(ColorUtil.toHexEncoding(aLegend.getColor()));
         legend.setAttributeNode(color);

         Attr legendType = doc.createAttribute("LegendType");
         Attr size;
         Attr style;
         Attr outlineColor;
         Attr drawOutline;
         Attr drawFill;
         legendType.setValue(aLegend.getBreakType().toString());
         switch (aLegend.getBreakType()) {
             case POINT_BREAK:
                 PointBreak aPB = (PointBreak) aLegend;
                 outlineColor = doc.createAttribute("OutlineColor");
                 size = doc.createAttribute("Size");
                 style = doc.createAttribute("Style");
                 drawOutline = doc.createAttribute("DrawOutline");
                 drawFill = doc.createAttribute("DrawFill");
                 Attr markerType = doc.createAttribute("MarkerType");
                 Attr fontName = doc.createAttribute("FontName");
                 Attr charIndex = doc.createAttribute("CharIndex");
                 Attr imagePath = doc.createAttribute("ImagePath");
                 Attr angle = doc.createAttribute("Angle");

                 //legendType.InnerText = "PointBreak";
                 outlineColor.setValue(ColorUtil.toHexEncoding(aPB.getOutlineColor()));
                 size.setValue(String.valueOf(aPB.getSize()));
                 style.setValue(aPB.getStyle().toString());
                 drawOutline.setValue(String.valueOf(aPB.isDrawOutline()));
                 drawFill.setValue(String.valueOf(aPB.isDrawFill()));
                 markerType.setValue(aPB.getMarkerType().toString());
                 fontName.setValue(aPB.getFontName());
                 charIndex.setValue(String.valueOf(aPB.getCharIndex()));
                 imagePath.setValue(aPB.getImagePath());
                 angle.setValue(String.valueOf(aPB.getAngle()));

                 legend.setAttributeNode(legendType);
                 legend.setAttributeNode(outlineColor);
                 legend.setAttributeNode(size);
                 legend.setAttributeNode(style);
                 legend.setAttributeNode(drawOutline);
                 legend.setAttributeNode(drawFill);
                 legend.setAttributeNode(markerType);
                 legend.setAttributeNode(fontName);
                 legend.setAttributeNode(charIndex);
                 legend.setAttributeNode(imagePath);
                 legend.setAttributeNode(angle);
                 break;
             case LABEL_BREAK:
                 LabelBreak aLB = (LabelBreak) aLegend;
                 Attr text = doc.createAttribute("Text");
                 angle = doc.createAttribute("Angle");
                 fontName = doc.createAttribute("FontName");
                 Attr fontSize = doc.createAttribute("FontSize");
                 Attr fontBold = doc.createAttribute("FontBold");
                 Attr yShift = doc.createAttribute("YShift");

                 //legendType.InnerText = "LabelBreak";
                 text.setValue(aLB.getText());
                 angle.setValue(String.valueOf(aLB.getAngle()));
                 fontName.setValue(aLB.getFont().getName());
                 fontSize.setValue(String.valueOf(aLB.getFont().getSize()));
                 fontBold.setValue(String.valueOf(aLB.getFont().isBold()));
                 yShift.setValue(String.valueOf(aLB.getYShift()));

                 legend.setAttributeNode(legendType);
                 legend.setAttributeNode(text);
                 legend.setAttributeNode(angle);
                 legend.setAttributeNode(fontName);
                 legend.setAttributeNode(fontSize);
                 legend.setAttributeNode(fontBold);
                 legend.setAttributeNode(yShift);
                 break;
             case CHART_BREAK:
                 ChartBreak aChB = (ChartBreak) aLegend;
                 Attr shapeIndex = doc.createAttribute("ShapeIndex");
                 Attr chartType = doc.createAttribute("ChartType");
                 Attr chartData = doc.createAttribute("ChartData");
                 Attr xShift = doc.createAttribute("XShift");
                 yShift = doc.createAttribute("YShift");
                 fontName = doc.createAttribute("FontName");
                 fontSize = doc.createAttribute("FontSize");
                 Attr labelColor = doc.createAttribute("LabelColor");

                 shapeIndex.setValue(String.valueOf(aChB.getShapeIndex()));
                 //legendType.InnerText = "ChartBreak";
                 chartType.setValue(aChB.getChartType().toString());
                 String cdata = "";
                 for (int i = 0; i < aChB.getItemNum(); i++) {
                     if (i == 0) {
                         cdata = String.valueOf(aChB.getChartData().get(i));
                     } else {
                         cdata += "," + String.valueOf(aChB.getChartData().get(i));
                     }
                 }
                 chartData.setValue(cdata);
                 xShift.setValue(String.valueOf(aChB.getXShift()));
                 yShift.setValue(String.valueOf(aChB.getYShift()));
                 fontName.setValue(aChB.getLabelFont().getFontName());
                 fontSize.setValue(String.valueOf(aChB.getLabelFont().getSize()));
                 labelColor.setValue(ColorUtil.toHexEncoding(aChB.getLabelColor()));

                 legend.setAttributeNode(legendType);
                 legend.setAttributeNode(shapeIndex);
                 legend.setAttributeNode(chartType);
                 legend.setAttributeNode(chartData);
                 legend.setAttributeNode(xShift);
                 legend.setAttributeNode(yShift);
                 legend.setAttributeNode(fontName);
                 legend.setAttributeNode(fontSize);
                 legend.setAttributeNode(labelColor);
                 break;
             case VECTOR_BREAK:
                 //legendType.InnerText = "VectorBreak";
                 legend.setAttributeNode(legendType);
                 break;
             case POLYLINE_BREAK:
                 PolylineBreak aPLB = (PolylineBreak) aLegend;
                 size = doc.createAttribute("Size");
                 style = doc.createAttribute("Style");
                 Attr drawSymbol = doc.createAttribute("DrawSymbol");
                 Attr symbolSize = doc.createAttribute("SymbolSize");
                 Attr symbolStyle = doc.createAttribute("SymbolStyle");
                 Attr symbolColor = doc.createAttribute("SymbolColor");
                 Attr symbolInterval = doc.createAttribute("SymbolInterval");

                 //legendType.InnerText = "PolylineBreak";
                 size.setValue(String.valueOf(aPLB.getWidth()));
                 style.setValue(aPLB.getStyle().toString());
                 drawSymbol.setValue(String.valueOf(aPLB.isDrawSymbol()));
                 symbolSize.setValue(String.valueOf(aPLB.getSymbolSize()));
                 symbolStyle.setValue(String.valueOf(aPLB.getSymbolStyle()));
                 symbolColor.setValue(ColorUtil.toHexEncoding(aPLB.getSymbolColor()));
                 symbolInterval.setValue(String.valueOf(aPLB.getSymbolInterval()));

                 legend.setAttributeNode(legendType);
                 legend.setAttributeNode(size);
                 legend.setAttributeNode(style);
                 legend.setAttributeNode(drawSymbol);
                 legend.setAttributeNode(symbolSize);
                 legend.setAttributeNode(symbolStyle);
                 legend.setAttributeNode(symbolColor);
                 legend.setAttributeNode(symbolInterval);
                 break;
             case POLYGON_BREAK:
                 PolygonBreak aPGB = (PolygonBreak) aLegend;
                 outlineColor = doc.createAttribute("OutlineColor");
                 drawOutline = doc.createAttribute("DrawOutline");
                 drawFill = doc.createAttribute("DrawFill");
                 Attr outlineSize = doc.createAttribute("OutlineSize");
                 //Attr usingHatchStyle = doc.createAttribute("UsingHatchStyle");
                 //style = doc.createAttribute("Style");
                 Attr backColor = doc.createAttribute("BackColor");
                 //Attr transparencyPer = doc.createAttribute("TransparencyPercent");
                 Attr isMaskout = doc.createAttribute("IsMaskout");

                 //legendType.InnerText = "PolygonBreak";
                 outlineColor.setValue(ColorUtil.toHexEncoding(aPGB.getOutlineColor()));
                 drawOutline.setValue(String.valueOf(aPGB.isDrawOutline()));
                 drawFill.setValue(String.valueOf(aPGB.isDrawFill()));
                 outlineSize.setValue(String.valueOf(aPGB.getOutlineSize()));
                 //usingHatchStyle.setValue(String.valueOf(aPGB.getUsingHatchStyle()));
                 //style.setValue(String.valueOf(aPGB.getStyle()));
                 backColor.setValue(ColorUtil.toHexEncoding(aPGB.getBackColor()));
                 //transparencyPer.InnerText = aPGB.TransparencyPercent.ToString();
                 isMaskout.setValue(String.valueOf(aPGB.isMaskout()));

                 legend.setAttributeNode(legendType);
                 legend.setAttributeNode(outlineColor);
                 legend.setAttributeNode(drawOutline);
                 legend.setAttributeNode(drawFill);
                 legend.setAttributeNode(outlineSize);
                 //legend.setAttributeNode(usingHatchStyle);
                 //legend.setAttributeNode(style);
                 legend.setAttributeNode(backColor);
                 //legend.setAttributeNode(transparencyPer);
                 legend.setAttributeNode(isMaskout);
                 break;
         }

         parent.appendChild(legend);
     }

     /**
      * Import from xml node
      *
      * @param graphicNode Graphic xml node
      */
     public void importFromXML(Element graphicNode) {
         Node shape = graphicNode.getElementsByTagName("Shape").item(0);
         this.geometry = loadShape(shape);

         Node legend = graphicNode.getElementsByTagName("Legend").item(0);
         this.legendBreak = loadLegend(legend, this.geometry.getGeometryType());

         updateResizeAbility();
     }

     protected Geometry loadShape(Node shapeNode) {
         Geometry aShape = null;
         try {
             GeometryType shapeType = GeometryType.valueOf(shapeNode.getAttributes().getNamedItem("ShapeType").getNodeValue());
             switch (shapeType) {
                 case POINT:
                 case MULTI_POINT:
                     aShape = new Point();
                     break;
                 case WIND_ARROW:
                     aShape = new WindArrow();
                     break;
                 case LINESTRING:
                 case MULTI_LINESTRING:
                     aShape = new MultiLineString();
                     break;
                 case CURVE_LINE:
                     aShape = new CurveLineString();
                     break;
                 case CIRCLE:
                     aShape = new Circle();
                     break;
                 case POLYGON:
                 case MULTI_POLYGON:
                 case RECTANGLE:
                     aShape = new MultiPolygon();
                     break;
                 case CURVE_POLYGON:
                     aShape = new CurvePolygon();
                     break;
                 case ELLIPSE:
                     aShape = new Ellipse();
                     break;
             }

             aShape.setVisible(Boolean.parseBoolean(shapeNode.getAttributes().getNamedItem("Visible").getNodeValue()));
             aShape.setSelected(Boolean.parseBoolean(shapeNode.getAttributes().getNamedItem("Selected").getNodeValue()));
             if (aShape.getGeometryType() == GeometryType.ELLIPSE){
                 Node angleNode = shapeNode.getAttributes().getNamedItem("Angle");
                 if (angleNode != null)
                     ((Ellipse)aShape).setAngle(Float.parseFloat(angleNode.getNodeValue()));
             }

             List<Coordinate> pointList = new ArrayList<>();
             Node pointsNode = ((Element)shapeNode).getElementsByTagName("Points").item(0);
             NodeList nl = ((Element)pointsNode).getElementsByTagName("Point");
             for (int i = 0; i < nl.getLength(); i++) {
                 Node pNode = nl.item(i);
                 Coordinate aPoint = new Coordinate(Double.parseDouble(pNode.getAttributes().getNamedItem("X").getNodeValue()),
                         Double.parseDouble(pNode.getAttributes().getNamedItem("Y").getNodeValue()));
                 pointList.add(aPoint);
             }
             aShape.setCoordinates(pointList);
         } catch (Exception e) {
         }

         return aShape;
     }

     protected ColorBreak loadLegend(Node legendNode, GeometryType shapeType) {
         ColorBreak legend = new ColorBreak();
         try {
             Color color = ColorUtil.parseToColor(legendNode.getAttributes().getNamedItem("Color").getNodeValue());
             String legendType = legendNode.getAttributes().getNamedItem("LegendType").getNodeValue();
             BreakTypes breakType = BreakTypes.valueOfBack(legendType);
             switch (breakType) {
                 case POINT_BREAK:
                     PointBreak aPB = new PointBreak();
                     try {
                         aPB.setColor(color);
                         aPB.setDrawFill(Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("DrawFill").getNodeValue()));
                         aPB.setDrawOutline(Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("DrawOutline").getNodeValue()));
                         aPB.setOutlineColor(ColorUtil.parseToColor(legendNode.getAttributes().getNamedItem("OutlineColor").getNodeValue()));
                         aPB.setSize(Float.parseFloat(legendNode.getAttributes().getNamedItem("Size").getNodeValue()));
                         aPB.setStyle(PointStyle.valueOfBack(legendNode.getAttributes().getNamedItem("Style").getNodeValue()));
                         aPB.setMarkerType(MarkerType.valueOfBack(legendNode.getAttributes().getNamedItem("MarkerType").getNodeValue()));
                         aPB.setFontName(legendNode.getAttributes().getNamedItem("FontName").getNodeValue());
                         aPB.setCharIndex(Integer.parseInt(legendNode.getAttributes().getNamedItem("CharIndex").getNodeValue()));
                         aPB.setImagePath(legendNode.getAttributes().getNamedItem("ImagePath").getNodeValue());
                         aPB.setAngle(Float.parseFloat(legendNode.getAttributes().getNamedItem("Angle").getNodeValue()));
                     } catch (Exception e) {
                     } finally {
                         legend = aPB;
                     }
                     break;
                 case LABEL_BREAK:
                     LabelBreak aLB = new LabelBreak();
                     try {
                         aLB.setColor(color);
                         aLB.setAngle(Float.parseFloat(legendNode.getAttributes().getNamedItem("Angle").getNodeValue()));
                         aLB.setText(legendNode.getAttributes().getNamedItem("Text").getNodeValue());
                         String fontName = legendNode.getAttributes().getNamedItem("FontName").getNodeValue();
                         float fontSize = Float.parseFloat(legendNode.getAttributes().getNamedItem("FontSize").getNodeValue());
                         boolean fontBold = Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("FontBold").getNodeValue());
                         if (fontBold) {
                             aLB.setFont(new Font(fontName, Font.BOLD, (int) fontSize));
                         } else {
                             aLB.setFont(new Font(fontName, Font.PLAIN, (int) fontSize));
                         }

                         aLB.setYShift(Float.parseFloat(legendNode.getAttributes().getNamedItem("YShift").getNodeValue()));
                     } catch (Exception e) {
                     } finally {
                         legend = aLB;
                     }
                     break;
                 case CHART_BREAK:
                     ChartBreak aChB = new ChartBreak(ChartTypes.BAR_CHART);
                     try {
                         ChartTypes chartType = ChartTypes.valueOfBack(legendNode.getAttributes().getNamedItem("ChartType").getNodeValue());
                         aChB = new ChartBreak(chartType);
                         aChB.setShapeIndex(Integer.parseInt(legendNode.getAttributes().getNamedItem("ShapeIndex").getNodeValue()));
                         List<Float> cData = new ArrayList<Float>();
                         String[] cDataStr = legendNode.getAttributes().getNamedItem("ChartData").getNodeValue().split(",");
                         for (int i = 0; i < cDataStr.length; i++) {
                             cData.add(Float.parseFloat(cDataStr[i]));
                         }

                         aChB.setChartData(cData);
                         aChB.setXShift(Integer.parseInt(legendNode.getAttributes().getNamedItem("XShift").getNodeValue()));
                         aChB.setYShift(Integer.parseInt(legendNode.getAttributes().getNamedItem("YShift").getNodeValue()));
                         String fontName = legendNode.getAttributes().getNamedItem("FontName").getNodeValue();
                         float fontSize = Float.parseFloat(legendNode.getAttributes().getNamedItem("FontSize").getNodeValue());
                         aChB.setLabelFont(new Font(fontName, Font.PLAIN, (int)fontSize));
                         aChB.setLabelColor(ColorUtil.parseToColor(legendNode.getAttributes().getNamedItem("LabelColor").getNodeValue()));
                     } catch (Exception e) {
                     } finally {
                         legend = aChB;
                     }
                     break;
                 case VECTOR_BREAK:
                     VectorBreak aVB = new VectorBreak();
                     try {
                         aVB.setColor(color);
                     } catch (Exception e) {
                     } finally {
                         legend = aVB;
                     }
                     break;
                 case POLYLINE_BREAK:
                     PolylineBreak aPLB = new PolylineBreak();
                     try {
                         aPLB.setColor(color);
                         aPLB.setWidth(Float.parseFloat(legendNode.getAttributes().getNamedItem("Size").getNodeValue()));
                         aPLB.setStyle(LineStyles.valueOfBack(legendNode.getAttributes().getNamedItem("Style").getNodeValue()));
                         aPLB.setDrawSymbol(Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("DrawSymbol").getNodeValue()));
                         aPLB.setSymbolSize(Float.parseFloat(legendNode.getAttributes().getNamedItem("SymbolSize").getNodeValue()));
                         aPLB.setSymbolStyle(PointStyle.valueOfBack(legendNode.getAttributes().getNamedItem("SymbolStyle").getNodeValue()));
                         aPLB.setSymbolColor(ColorUtil.parseToColor(legendNode.getAttributes().getNamedItem("SymbolColor").getNodeValue()));
                         aPLB.setSymbolInterval(Integer.parseInt(legendNode.getAttributes().getNamedItem("SymbolInterval").getNodeValue()));
                     } catch (Exception e) {
                     } finally {
                         legend = aPLB;
                     }
                     break;
                 case POLYGON_BREAK:
                     PolygonBreak aPGB = new PolygonBreak();
                     try {
                         aPGB.setColor(color);
                         aPGB.setDrawFill(Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("DrawFill").getNodeValue()));
                         aPGB.setDrawOutline(Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("DrawOutline").getNodeValue()));
                         aPGB.setOutlineSize(Float.parseFloat(legendNode.getAttributes().getNamedItem("OutlineSize").getNodeValue()));
                         aPGB.setOutlineColor(ColorUtil.parseToColor(legendNode.getAttributes().getNamedItem("OutlineColor").getNodeValue()));
                         //aPGB.UsingHatchStyle = bool.Parse(legendNode.Attributes["UsingHatchStyle"].InnerText);
                         //aPGB.Style = (HatchStyle)Enum.Parse(typeof(HatchStyle), legendNode.Attributes["Style"].InnerText, true);
                         aPGB.setBackColor(ColorUtil.parseToColor(legendNode.getAttributes().getNamedItem("BackColor").getNodeValue()));
                         //aPGB.TransparencyPercent = int.Parse(legendNode.Attributes["TransparencyPercent"].InnerText);
                         aPGB.setMaskout(Boolean.parseBoolean(legendNode.getAttributes().getNamedItem("IsMaskout").getNodeValue()));
                     } catch (Exception e) {
                     } {
                     legend = aPGB;
                 }
                 break;
             }
         } catch (Exception e) {
         }
         return legend;
     }
     // </editor-fold>
 }
