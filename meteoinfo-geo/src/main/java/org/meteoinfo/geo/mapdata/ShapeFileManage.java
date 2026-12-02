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
 package org.meteoinfo.geo.mapdata;

 import org.meteoinfo.chart.graphic.GeoGraphicCollection;
 import org.meteoinfo.geometry.*;
 import org.meteoinfo.geometry.Polygon;
 import org.meteoinfo.geometry.geoprocess.GeoComputation;
 import org.meteoinfo.common.io.EndianDataOutputStream;
 import org.meteoinfo.geo.layer.LayerDrawType;
 import org.meteoinfo.geo.layer.VectorLayer;
 import org.meteoinfo.geo.legend.LegendManage;
 import org.meteoinfo.chart.graphic.GraphicCollection;
 import org.meteoinfo.geometry.Point;
 import org.meteoinfo.projection.ProjectionInfo;
 import org.meteoinfo.table.AttributeTable;

 import java.awt.*;
 import java.io.*;
 import java.nio.Buffer;
 import java.nio.ByteBuffer;
 import java.nio.ByteOrder;
 import java.nio.file.Files;
 import java.util.ArrayList;
 import java.util.Collections;
 import java.util.List;
 import java.util.logging.Level;
 import java.util.logging.Logger;

 /**
  * Shape file read and write
  *
  * @author yaqiang
  */
 public class ShapeFileManage {

     private final static String ENCODING = "UTF-8";

     /**
      * Load shape file
      *
      * @param shpFilePath Shape file path
      * @return Vector layer
      * @throws IOException
      * @throws FileNotFoundException
      */
     public static VectorLayer loadShapeFile(String shpFilePath) throws IOException, FileNotFoundException, Exception {
         String cpgFilePath = shpFilePath.replaceFirst(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".cpg");
         File cpgFile = new File(cpgFilePath);
         String encoding = ENCODING;
         if (cpgFile.exists()){
             BufferedReader sr = new BufferedReader(new FileReader(cpgFile));
             String ec = sr.readLine().trim();
             sr.close();
             encoding = ec;
         }
         return loadShapeFile(shpFilePath, encoding);
     }

     /**
      * Load shape file
      *
      * @param shpFilePath Shape file path
      * @param encoding Encoding
      * @return Vector layer
      * @throws IOException
      * @throws FileNotFoundException
      */
     public static VectorLayer loadShapeFile(String shpFilePath, String encoding) throws IOException, FileNotFoundException, Exception {
         //Set file names
         String shxFilePath = shpFilePath.replace(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".shx");
         String dbfFilePath = shpFilePath.replace(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".dbf");
         String projFilePath = shpFilePath.replace(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".prj");
         File shpFile = new File(shpFilePath);
         File dbfFile = new File(dbfFilePath);
         File shxFile = new File(shxFilePath);
         File prjFile = new File(projFilePath);
         if (!shxFile.exists()) {
             shxFilePath = shxFilePath.replace(".shx", ".SHX");
             shxFile = new File(shxFilePath);
         }
         if (!dbfFile.exists()) {
             dbfFilePath = dbfFilePath.replace(".dbf", ".DBF");
             dbfFile = new File(dbfFilePath);
         }
         if (!prjFile.exists()) {
             projFilePath = projFilePath.replace(".prj", ".PRJ");
             prjFile = new File(projFilePath);
         }

         //Read shx file
         if ("".equals(shxFilePath)) {
             //  MessageBox.Show("Open shx file error");
             return null;
         }

         long BytesSum = shxFile.length();  //Get file byte length
         int shapeNum = (int) (BytesSum - 100) / 8;  //Get total number of records
         loadShxFile(shxFile);

         //Open shp file
         DataInputStream br = new DataInputStream(new BufferedInputStream(Files.newInputStream(shpFile.toPath())));
         VectorLayer aLayer;
         //byte[] arr = new byte[(int)shpFile.length()];
         byte[] arr = new byte[100];
         br.read(arr);
         ByteBuffer buffer = ByteBuffer.wrap(arr);
         buffer.order(ByteOrder.LITTLE_ENDIAN);
         ((Buffer)buffer).position(32);
         //br.skipBytes(32);  //先读出36个字节,紧接着是Box边界合
         int aShapeType = buffer.getInt();
         ShapeFileType aST = ShapeFileType.valueOf(aShapeType);
         //aLayer = new VectorLayer(aST);
         Extent aExtent = new Extent();
         aExtent.minX = buffer.getDouble();  //读出整个shp图层的边界合
         aExtent.minY = buffer.getDouble();
         aExtent.maxX = buffer.getDouble();
         aExtent.maxY = buffer.getDouble();

         //br.skipBytes(32);  //   shp中尚未使用的边界盒
         //buffer.position(buffer.position() + 32);

         //Get Shape Data
         switch (aST) {
             case POINT://single point
                 aLayer = readPointShapes(br, shapeNum);
                 break;
             case POINT_Z:
                 aLayer = readPointZShapes(br, shapeNum);
                 break;
             case POLYLINE:    //Polyline layer
                 aLayer = readPolylineShapes(br, shapeNum);
                 break;
             case POLYLINE_Z:
                 aLayer = readPolylineZShapes(br, shapeNum);
                 break;
             case POLYGON:    //Polygon layer
                 aLayer = readPolygonShapes(br, shapeNum);
                 break;
             case POLYGON_M:
                 aLayer = readPolygonMShapes(br, shapeNum);
                 break;
             case POLYGON_Z:
                 aLayer = readPolygonZShapes(br, shapeNum);
                 break;
             default:
                 System.out.println("The shape type is not supported: " + aST.toString());
                 return null;
         }
         br.close();

         if (aLayer != null) {
             aLayer.setExtent(aExtent);

             //Layer property
             aLayer.setLayerDrawType(LayerDrawType.MAP);
             aLayer.setFileName(shpFilePath);
             aLayer.setLayerName(shpFile.getName());
             aLayer.setVisible(true);

             //read out the layer attribute information
             AttributeTable attrTable = loadDbfFile(shpFilePath, encoding);
             aLayer.setAttributeTable(attrTable);

             //Get projection information
             if (prjFile.exists()) {
                 aLayer.setProjInfo(loadProjFile(prjFile));
             }
         }

         return aLayer;

     }

     private static void readHeader(DataInputStream br) throws IOException {
         int i;

         int FileCode = swapByteOrder(br.readInt());
         for (i = 0; i < 5; i++) {
             br.readInt();
         }
         int FileLength = swapByteOrder(br.readInt());
         int Version = br.readInt();
         int aShapeType = br.readInt();
         Extent aExtent = new Extent();
         aExtent.minX = br.readDouble();
         aExtent.minY = br.readDouble();
         aExtent.maxX = br.readDouble();
         aExtent.maxY = br.readDouble();
         for (i = 0; i < 4; i++) {
             br.readDouble();
         }
     }

     private static VectorLayer readPointShapes(DataInputStream br, int shapeNum) throws IOException {
         int RecordNum, ContentLength, aShapeType;
         double x, y;
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POINT);
         byte[] bytes = new byte[28 * shapeNum];
         br.read(bytes);
         ByteBuffer buffer = ByteBuffer.wrap(bytes);

         for (int i = 0; i < shapeNum; i++) {

             //br.ReadBytes(12); //记录头8个字节和一个int(4个字节)的shapetype
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             x = buffer.getDouble();
             y = buffer.getDouble();

             Coordinate c = new Coordinate(x, y);
             aLayer.addShape(new Point(c));
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.POINT, Color.black, 5));
         return aLayer;
     }

     private static VectorLayer readPointZShapes(DataInputStream br, int shapeNum) throws IOException {
         int RecordNum, ContentLength, aShapeType;
         double x, y, z, m;
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POINT_Z);
         byte[] bytes = new byte[44 * shapeNum];
         br.read(bytes);
         ByteBuffer buffer = ByteBuffer.wrap(bytes);

         for (int i = 0; i < shapeNum; i++) {
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             x = buffer.getDouble();
             y = buffer.getDouble();
             z = buffer.getDouble();
             m = buffer.getDouble();

             Coordinate c = new Coordinate(x, y, z, m);
             aLayer.addShape(new Point(c));
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.POINT, Color.black, 5));
         return aLayer;
     }

     private static VectorLayer readPolylineShapes(DataInputStream br, int shapeNum) throws IOException {
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POLYLINE);
         int RecordNum, ContentLength, aShapeType;
         double x, y;
         byte[] bytes;
         ByteBuffer buffer;

         //PointZ aPoint;
         for (int i = 0; i < shapeNum; i++) {
             bytes = new byte[8];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             bytes = new byte[ContentLength * 2];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             MultiLineString aPL = new MultiLineString();
             Extent extent = new Extent();
             extent.minX = buffer.getDouble();
             extent.minY = buffer.getDouble();
             extent.maxX = buffer.getDouble();
             extent.maxY = buffer.getDouble();
             aPL.setExtent(extent);

             aPL.setPartNum(buffer.getInt());
             int numPoints = buffer.getInt();
             aPL.parts = new int[aPL.getNumParts()];
             List<Coordinate> points = new ArrayList<>();

             //firstly read out parts begin pos in file
             for (int j = 0; j < aPL.getNumParts(); j++) {
                 aPL.parts[j] = buffer.getInt();
             }

             //read out coordinates
             for (int j = 0; j < numPoints; j++) {
                 x = buffer.getDouble();
                 y = buffer.getDouble();
                 Coordinate aPoint = new Coordinate();
                 aPoint.x = x;
                 aPoint.y = y;
                 points.add(aPoint);
             }
             aPL.setCoordinates(points);
             aLayer.addShape(aPL);
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.LINESTRING, Color.darkGray, 1.0F));

         return aLayer;
     }

     private static VectorLayer readPolylineZShapes(DataInputStream br, int shapeNum) throws IOException {
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POLYLINE_Z);
         int RecordNum, ContentLength, aShapeType;
         double x, y;
         byte[] bytes;
         ByteBuffer buffer;

         //PointZ aPoint;
         for (int i = 0; i < shapeNum; i++) {
             //br.skipBytes(12);
             bytes = new byte[8];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             //br.skipBytes(12);
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             bytes = new byte[ContentLength * 2];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             //Read bounding box
             MultiLineString aPL = new MultiLineString();
             Extent extent = new Extent();
             extent.minX = buffer.getDouble();
             extent.minY = buffer.getDouble();
             extent.maxX = buffer.getDouble();
             extent.maxY = buffer.getDouble();
             aPL.setExtent(extent);

             aPL.setPartNum(buffer.getInt());
             int numPoints = buffer.getInt();
             aPL.parts = new int[aPL.getNumParts()];
             List<Coordinate> points = new ArrayList<>();

             //firstly read out parts begin position in file
             for (int j = 0; j < aPL.getNumParts(); j++) {
                 aPL.parts[j] = buffer.getInt();
             }

             //read out coordinates
             for (int j = 0; j < numPoints; j++) {
                 x = buffer.getDouble();
                 y = buffer.getDouble();
                 Coordinate aPoint = new Coordinate();
                 aPoint.x = x;
                 aPoint.y = y;
                 points.add(aPoint);
             }
             //aPL.Points = points;

             //Read Z
             double zmin = buffer.getDouble();
             double zmax = buffer.getDouble();
             double[] zArray = new double[numPoints];
             for (int j = 0; j < numPoints; j++) {
                 zArray[j] = buffer.getDouble();
             }

             //Read measure
             double[] mArray = new double[numPoints];
             if (buffer.position() < buffer.capacity()) {
                 double mmin = buffer.getDouble();
                 double mmax = buffer.getDouble();
                 for (int j = 0; j < numPoints; j++) {
                     mArray[j] = buffer.getDouble();
                 }
             }

             //Get pointZ list
             List<Coordinate> pointZs = new ArrayList<>();
             for (int j = 0; j < numPoints; j++) {
                 pointZs.add(new Coordinate(points.get(j).x, points.get(j).y, zArray[j], mArray[j]));
             }

             aPL.setCoordinates(pointZs);
             aLayer.addShape(aPL);
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.LINESTRING, Color.darkGray, 1.0F));

         return aLayer;
     }

     private static VectorLayer readPolygonShapes(DataInputStream br, int shapeNum) throws IOException {
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POLYGON);
         int RecordNum, ContentLength, aShapeType;
         double x, y;
         byte[] bytes;
         ByteBuffer buffer;

         for (int i = 0; i < shapeNum; i++) {
             bytes = new byte[8];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             bytes = new byte[ContentLength * 2];
             br.read(bytes);

             if (ContentLength < 40) {
                 System.out.println(String.format("Too short content length of %d at shape %d", ContentLength, i + 1));
                 continue;
             }

             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             MultiPolygon aSPG = new MultiPolygon();
             Extent extent = new Extent();
             extent.minX = buffer.getDouble();
             extent.minY = buffer.getDouble();
             extent.maxX = buffer.getDouble();
             extent.maxY = buffer.getDouble();
             aSPG.setExtent(extent);
             aSPG.setPartNum(buffer.getInt());
             int numPoints = buffer.getInt();
             aSPG.parts = new int[aSPG.getNumParts()];
             List<Coordinate> points = new ArrayList<>();

             //firstly read out parts begin pos in file
             for (int j = 0; j < aSPG.getNumParts(); j++) {
                 aSPG.parts[j] = buffer.getInt();
             }

             //read out coordinates
             for (int j = 0; j < numPoints; j++) {
                 x = buffer.getDouble();
                 y = buffer.getDouble();
                 Coordinate aPoint = new Coordinate();
                 aPoint.x = x;
                 aPoint.y = y;
                 points.add(aPoint);
             }
             aSPG.setCoordinates(points);
             aLayer.addShape(aSPG);
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, new Color(255, 251, 195), 1.0F));

         return aLayer;
     }

     private static VectorLayer readPolygonMShapes(DataInputStream br, int shapeNum) throws IOException {
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POLYGON_M);
         int RecordNum, ContentLength, aShapeType;
         double x, y;
         byte[] bytes;
         ByteBuffer buffer;

         for (int i = 0; i < shapeNum; i++) {
             bytes = new byte[8];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             bytes = new byte[ContentLength * 2];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             MultiPolygon aSPG = new MultiPolygon();
             Extent extent = new Extent();
             extent.minX = buffer.getDouble();
             extent.minY = buffer.getDouble();
             extent.maxX = buffer.getDouble();
             extent.maxY = buffer.getDouble();
             aSPG.setExtent(extent);
             aSPG.setPartNum(buffer.getInt());
             int numPoints = buffer.getInt();
             aSPG.parts = new int[aSPG.getNumParts()];
             List<Coordinate> points = new ArrayList<>();

             //firstly read out parts begin pos in file
             for (int j = 0; j < aSPG.getNumParts(); j++) {
                 aSPG.parts[j] = buffer.getInt();
             }

             //read out coordinates
             for (int j = 0; j < numPoints; j++) {
                 x = buffer.getDouble();
                 y = buffer.getDouble();
                 Coordinate aPoint = new Coordinate();
                 aPoint.x = x;
                 aPoint.y = y;
                 points.add(aPoint);
             }

             //Read measure
             double mmin = buffer.getDouble();
             double mmax = buffer.getDouble();
             double[] mArray = new double[numPoints];
             for (int j = 0; j < numPoints; j++) {
                 mArray[j] = buffer.getDouble();
             }

             //Get pointM list
             List<Coordinate> pointMs = new ArrayList<>();
             for (int j = 0; j < numPoints; j++) {
                 pointMs.add(new Coordinate(points.get(j).x, points.get(j).y, Double.NaN, mArray[j]));
             }

             aSPG.setCoordinates(pointMs);
             aLayer.addShape(aSPG);
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, new Color(255, 251, 195), 1.0F));

         return aLayer;
     }

     private static VectorLayer readPolygonZShapes(DataInputStream br, int shapeNum) throws IOException {
         VectorLayer aLayer = new VectorLayer(ShapeFileType.POLYGON_Z);
         int RecordNum, ContentLength, aShapeType;
         double x, y;
         byte[] bytes;
         ByteBuffer buffer;

         for (int i = 0; i < shapeNum; i++) {
             bytes = new byte[8];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.BIG_ENDIAN);
             RecordNum = buffer.getInt();
             ContentLength = buffer.getInt();

             bytes = new byte[ContentLength * 2];
             br.read(bytes);
             buffer = ByteBuffer.wrap(bytes);
             buffer.order(ByteOrder.LITTLE_ENDIAN);
             aShapeType = buffer.getInt();

             MultiPolygon aSPG = new MultiPolygon();
             Extent extent = new Extent();
             extent.minX = buffer.getDouble();
             extent.minY = buffer.getDouble();
             extent.maxX = buffer.getDouble();
             extent.maxY = buffer.getDouble();
             aSPG.setExtent(extent);
             aSPG.setPartNum(buffer.getInt());
             int numPoints = buffer.getInt();
             aSPG.parts = new int[aSPG.getNumParts()];
             List<Coordinate> points = new ArrayList<>();

             //firstly read out parts begin pos in file
             for (int j = 0; j < aSPG.getNumParts(); j++) {
                 aSPG.parts[j] = buffer.getInt();
             }

             //read out coordinates
             for (int j = 0; j < numPoints; j++) {
                 x = buffer.getDouble();
                 y = buffer.getDouble();
                 Coordinate aPoint = new Coordinate();
                 aPoint.x = x;
                 aPoint.y = y;
                 points.add(aPoint);
             }

             //Read Z
             double zmin = buffer.getDouble();
             double zmax = buffer.getDouble();
             double[] zArray = new double[numPoints];
             for (int j = 0; j < numPoints; j++) {
                 zArray[j] = buffer.getDouble();
             }

             //Read measure
             double[] mArray = new double[numPoints];
             if (buffer.hasRemaining()) {
                 double mmin = buffer.getDouble();
                 double mmax = buffer.getDouble();
                 for (int j = 0; j < numPoints; j++) {
                     mArray[j] = buffer.getDouble();
                 }
             }

             //Get pointZ list
             List<Coordinate> pointZs = new ArrayList<>();
             for (int j = 0; j < numPoints; j++) {
                 pointZs.add(new Coordinate(points.get(j).x, points.get(j).y, zArray[j], mArray[j]));
             }

             aSPG.setCoordinates(pointZs);
             aLayer.addShape(aSPG);
         }

         //Create legend scheme
         aLayer.setLegendScheme(LegendManage.createSingleSymbolLegendScheme(GeometryType.POLYGON, new Color(255, 251, 195), 1.0F));

         return aLayer;
     }

     private static void loadShxFile(File shxFile) throws FileNotFoundException, IOException {
         DataInputStream bridx = new DataInputStream(new BufferedInputStream(new FileInputStream(shxFile)));
         long BytesSum = shxFile.length();  //Get file byte length
         int shapeNum = (int) (BytesSum - 100) / 8;  //Get total number of records
         readHeader(bridx);

         int OffSet = 0, ContentLength = 0;
         for (int i = 0; i < shapeNum; i++) {
             OffSet = swapByteOrder(bridx.readInt());
             ContentLength = swapByteOrder(bridx.readInt());
         }

         bridx.close();
     }

//    /**
//     * Load DBF data file
//     * @param shpFileName Shape file name
//     * @return Attribute table
//     * @throws Exception
//     */
//    public static AttributeTable loadDbfFile(String shpFileName) throws Exception{
//        AttributeTable attrTable = new AttributeTable();
//        attrTable.open(shpFileName);
//        attrTable.fill(attrTable.getNumRecords());
//
//        return attrTable;
//    }

     /**
      * Load DBF data file
      * @param shpFileName Shape file name
      * @param encoding Encoding
      * @return Attribute table
      * @throws Exception
      */
     public static AttributeTable loadDbfFile(String shpFileName, String encoding) throws Exception{
         AttributeTable attrTable = new AttributeTable();
         attrTable.setEncoding(encoding);
         attrTable.open(shpFileName);
         attrTable.fill(attrTable.getNumRecords());

         return attrTable;
     }

     /**
      * Load projection file
      * @param projFile Projection file
      * @return Projection infomation
      * @throws FileNotFoundException
      * @throws IOException
      */
     public static ProjectionInfo loadProjFile(File projFile) throws FileNotFoundException, IOException {
         BufferedReader sr = new BufferedReader(new FileReader(projFile));
         String line;
         StringBuilder buffer = new StringBuilder();
         while ((line = sr.readLine()) != null) {
             buffer.append(line);
         }

         String esriString = buffer.toString();
         sr.close();

         ProjectionInfo projInfo = ProjectionInfo.factoryESRI(esriString);

         return projInfo;
     }

     /**
      * Save shape file
      * @param shpfilepath Shape file path
      * @param aLayer Vector layer
      * @return Boolean
      * @throws IOException
      */
     public static boolean saveShapeFile(String shpfilepath, VectorLayer aLayer) throws IOException {
         return saveShapeFile(shpfilepath, aLayer, null);
     }

     /**
      * Save shape file
      * @param shpfilepath Shape file path
      * @param aLayer Vector layer
      * @param encoding Encoding
      * @throws IOException
      */
     public static boolean saveShapeFile(String shpfilepath, VectorLayer aLayer, String encoding) throws IOException {
         String shxfilepath = shpfilepath.replace(shpfilepath.substring(shpfilepath.lastIndexOf(".")), ".shx");
         String dbffilepath = shpfilepath.replace(shpfilepath.substring(shpfilepath.lastIndexOf(".")), ".dbf");
         String projFilePath = shpfilepath.replace(shpfilepath.substring(shpfilepath.lastIndexOf(".")), ".prj");

         switch (aLayer.getShapeType()) {
             case POINT:
             case POINT_Z:
             case POLYLINE:
             case POLYLINE_Z:
             case POLYGON:
             case POLYGON_Z:
                 writeShxFile(shxfilepath, aLayer);
                 writeShpFile(shpfilepath, aLayer);
                 if (encoding == null) {
                     writeDbfFile(dbffilepath, aLayer);
                 } else {
                     writeDbfFile(dbffilepath, aLayer, encoding);
                 }
                 writeProjFile(projFilePath, aLayer);
                 return true;
             default:
                 return false;
         }
     }

     /**
      * Save shape file
      * @param shpFilePath Shape file path
      * @param graphics Graphics
      * @throws IOException
      */
     public static boolean saveShapeFile(String shpFilePath, GraphicCollection graphics) throws IOException {
         return saveShapeFile(shpFilePath, GeoGraphicCollection.factory(graphics), null);
     }

     /**
      * Save shape file
      * @param shpFilePath Shape file path
      * @param graphics Graphics
      * @param encoding Encoding
      * @throws IOException
      */
     public static boolean saveShapeFile(String shpFilePath, GraphicCollection graphics, String encoding) throws IOException {
         return saveShapeFile(shpFilePath, GeoGraphicCollection.factory(graphics), encoding);
     }

     /**
      * Save shape file
      * @param shpFilePath Shape file path
      * @param geoGraphics GeoGraphics
      * @param encoding Encoding
      * @throws IOException
      */
     public static boolean saveShapeFile(String shpFilePath, GeoGraphicCollection geoGraphics) throws IOException {
         return saveShapeFile(shpFilePath, geoGraphics, null);
     }

     /**
      * Save shape file
      * @param shpFilePath Shape file path
      * @param geoGraphics GeoGraphics
      * @param encoding Encoding
      * @throws IOException
      */
     public static boolean saveShapeFile(String shpFilePath, GeoGraphicCollection geoGraphics, String encoding) throws IOException {
         String shxFilePath = shpFilePath.replace(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".shx");
         String dbfFilePath = shpFilePath.replace(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".dbf");
         String projFilePath = shpFilePath.replace(shpFilePath.substring(shpFilePath.lastIndexOf(".")), ".prj");

         switch (geoGraphics.getShapeType()) {
             case POINT:
             case MULTI_POINT:
             case LINESTRING:
             case MULTI_LINESTRING:
             case POLYGON:
             case MULTI_POLYGON:
                 writeShxFile(shxFilePath, geoGraphics);
                 writeShpFile(shpFilePath, geoGraphics);
                 if (encoding == null) {
                     writeDbfFile(dbfFilePath, geoGraphics.getAttributeTable());
                 } else {
                     writeDbfFile(dbfFilePath, geoGraphics.getAttributeTable(), encoding);
                 }
                 writeProjFile(projFilePath, geoGraphics.getProjInfo());
                 return true;
             default:
                 return false;
         }
     }

     private static void writeShpFile(String shpfilepath, VectorLayer aLayer) throws FileNotFoundException, IOException {
         File shpFile = new File(shpfilepath);
         EndianDataOutputStream bw = new EndianDataOutputStream(new BufferedOutputStream(new FileOutputStream(shpFile)));

         //Write header
         int FileLength = getShpFileLength(aLayer);
         writeHeader(bw, aLayer, FileLength);

         //Write records
         int RecordNumber;

         for (int i = 0; i < aLayer.getShapeNum(); i++) {
             Geometry aShape = aLayer.getShapes().get(i);
             RecordNumber = i + 1;
             writeRecord(bw, RecordNumber, aShape, aLayer.getShapeType());
         }

         //Close
         bw.close();
     }

     private static void writeShpFile(String shpFilePath, GraphicCollection graphics) throws FileNotFoundException, IOException {
         File shpFile = new File(shpFilePath);
         EndianDataOutputStream bw = new EndianDataOutputStream(new BufferedOutputStream(new FileOutputStream(shpFile)));

         //Write header
         int FileLength = getShpFileLength(graphics);
         writeHeader(bw, graphics, FileLength);

         //Write records
         int RecordNumber;

         for (int i = 0; i < graphics.getNumGraphics(); i++) {
             Geometry aShape = graphics.getShapes().get(i);
             RecordNumber = i + 1;
             writeRecord(bw, RecordNumber, aShape, ShapeFileType.fromShapeType(graphics.getShapeType()));
         }

         //Close
         bw.close();
     }

     private static int getShpFileLength(VectorLayer aLayer) {
         int fileLength = 50;

         for (int i = 0; i < aLayer.getShapeNum(); i++) {
             Geometry aShape = aLayer.getShapes().get(i);
             int cLen = getContentLength(aShape, aLayer.getShapeType());
             fileLength += 4 + cLen;
         }

         return fileLength;
     }

     private static int getShpFileLength(GraphicCollection graphics) {
         int fileLength = 50;

         for (int i = 0; i < graphics.getNumGraphics(); i++) {
             Geometry aShape = graphics.getShapes().get(i);
             int cLen = getContentLength(aShape, ShapeFileType.fromShapeType(graphics.getShapeType()));
             fileLength += 4 + cLen;
         }

         return fileLength;
     }

     /**
      * Get a multi line string geometry from a line geometry. Both
      * LineString and MultiLineString geometries are supported, so a single
      * LineString can be saved as a shape file record too.
      *
      * @param geometry The geometry
      * @return Multi line string geometry, or null if the geometry is not a line geometry
      */
     private static MultiLineString toMultiLineString(Geometry geometry) {
         if (geometry instanceof MultiLineString) {
             return (MultiLineString) geometry;
         } else if (geometry instanceof LineString) {
             return new MultiLineString(new LineString[]{(LineString) geometry});
         } else {
             return null;
         }
     }

     /**
      * Get a multi polygon geometry from a polygon geometry. Both Polygon and
      * MultiPolygon geometries are supported, so a single Polygon can be saved
      * as a shape file record too. For a Polygon the rings are oriented as the
      * shape file specification requires - the exterior ring clockwise and the
      * interior rings (holes) counterclockwise.
      *
      * @param geometry The geometry
      * @return Multi polygon geometry, or null if the geometry is not a polygon geometry
      */
     private static MultiPolygon toMultiPolygon(Geometry geometry) {
         if (geometry instanceof MultiPolygon) {
             return (MultiPolygon) geometry;
         } else if (geometry instanceof Polygon) {
             Polygon polygon = (Polygon) geometry;
             if (polygon.isEmpty()) {
                 MultiPolygon empty = new MultiPolygon();
                 empty.setPartNum(0);
                 empty.parts = new int[0];
                 return empty;
             }
             List<Coordinate> outline = new ArrayList<>(polygon.getOutLine());
             if (outline.size() > 2 && !GeoComputation.isClockwise(outline)) {
                 Collections.reverse(outline);
             }
             List<LinearRing> holes = new ArrayList<>();
             for (int i = 0; i < polygon.getNumInteriorRing(); i++) {
                 List<Coordinate> hole = new ArrayList<>(polygon.getHoleLine(i));
                 if (hole.size() > 2 && GeoComputation.isClockwise(hole)) {
                     Collections.reverse(hole);
                 }
                 holes.add(new LinearRing(hole));
             }
             return new MultiPolygon(new Polygon[]{new Polygon(new LinearRing(outline), holes)});
         } else {
             return null;
         }
     }

     /**
      * Get content length of a polyline or polygon record
      *
      * @param numParts Part number
      * @param numPoints Point number
      * @param hasZM If the record has Z and M values
      * @return Content length in words
      */
     private static int getContentLength(int numParts, int numPoints, boolean hasZM) {
         int contentLength = 2 + 4 * 4 + 2 + 2 + 2 * numParts + 4 * 2 * numPoints;
         if (hasZM) {
             contentLength += 4 + 4 + 4 * numPoints + 4 + 4 + 4 * numPoints;
         }

         return contentLength;
     }

     private static int getContentLength(Geometry aShape, ShapeFileType aST) {
         int contentLength = 0;
         switch (aST) {
             case POINT:
                 contentLength = 2 + 4 * 2;
                 break;
             case POINT_Z:
                 contentLength = 2 + 4 * 4;
                 break;
             case POLYLINE:
             case POLYLINE_Z: {
                 MultiLineString aPLS = toMultiLineString(aShape);
                 if (aPLS == null) {
                     throw new IllegalArgumentException(String.format(
                             "Geometry type %s can not be saved as shape file type %s",
                             aShape.getGeometryType(), aST));
                 }
                 contentLength = getContentLength(aPLS.getNumParts(), aPLS.getNumPoints(),
                         aST == ShapeFileType.POLYLINE_Z);
                 break;
             }
             case POLYGON:
             case POLYGON_Z: {
                 MultiPolygon aPGS = toMultiPolygon(aShape);
                 if (aPGS == null) {
                     throw new IllegalArgumentException(String.format(
                             "Geometry type %s can not be saved as shape file type %s",
                             aShape.getGeometryType(), aST));
                 }
                 contentLength = getContentLength(aPGS.getNumParts(), aPGS.getNumPoints(),
                         aST == ShapeFileType.POLYGON_Z);
                 break;
             }
         }

         return contentLength;
     }

     private static void writeRecord(EndianDataOutputStream bw, int RecordNumber, Geometry aShape, ShapeFileType aST) throws IOException {
         int ContentLength;

         ContentLength = getContentLength(aShape, aST);
         bw.writeIntBE(RecordNumber);
         bw.writeIntBE(ContentLength);
         bw.writeIntLE(aST.getValue());
         switch (aST) {
             case POINT:
                 Point aPS = (Point) aShape;
                 bw.writeDoubleLE(aPS.getCoordinate().x);
                 bw.writeDoubleLE(aPS.getCoordinate().y);
                 break;
             case POLYLINE:
                 writePolylineRecord(bw, toMultiLineString(aShape), false);
                 break;
             case POLYLINE_Z:
                 writePolylineRecord(bw, toMultiLineString(aShape), true);
                 break;
             case POLYGON:
                 writePolygonRecord(bw, toMultiPolygon(aShape), false);
                 break;
             case POLYGON_Z:
                 writePolygonRecord(bw, toMultiPolygon(aShape), true);
                 break;
         }
     }

     /**
      * Write bounding box, parts and points of a polyline record
      *
      * @param bw Data output stream
      * @param aPLS Multi line string geometry
      * @param hasZM If the record has Z and M values
      * @throws IOException
      */
     private static void writePolylineRecord(EndianDataOutputStream bw, MultiLineString aPLS, boolean hasZM) throws IOException {
         int i;
         Extent extent = aPLS.getExtent();
         if (extent == null) {
             extent = new Extent(0, 0, 0, 0);
         }
         bw.writeDoubleLE(extent.minX);
         bw.writeDoubleLE(extent.minY);
         bw.writeDoubleLE(extent.maxX);
         bw.writeDoubleLE(extent.maxY);
         bw.writeIntLE(aPLS.getNumParts());
         int numPoints = aPLS.getNumPoints();
         bw.writeIntLE(numPoints);
         for (i = 0; i < aPLS.getNumParts(); i++) {
             bw.writeIntLE(aPLS.parts[i]);
         }
         List<Coordinate> coordinates = aPLS.getCoordinates();
         for (i = 0; i < numPoints; i++) {
             bw.writeDoubleLE(coordinates.get(i).x);
             bw.writeDoubleLE(coordinates.get(i).y);
         }
         if (hasZM) {
             double[] zArray = aPLS.getZArray();
             double[] zRange = aPLS.getZRange();
             bw.writeDoubleLE(zRange[0]);
             bw.writeDoubleLE(zRange[1]);
             for (i = 0; i < numPoints; i++) {
                 bw.writeDoubleLE(zArray[i]);
             }
             double[] mArray = aPLS.getMArray();
             double[] mRange = aPLS.getMRange();
             bw.writeDoubleLE(mRange[0]);
             bw.writeDoubleLE(mRange[1]);
             for (i = 0; i < numPoints; i++) {
                 bw.writeDoubleLE(mArray[i]);
             }
         }
     }

     /**
      * Write bounding box, parts and points of a polygon record
      *
      * @param bw Data output stream
      * @param aPGS Multi polygon geometry
      * @param hasZM If the record has Z and M values
      * @throws IOException
      */
     private static void writePolygonRecord(EndianDataOutputStream bw, MultiPolygon aPGS, boolean hasZM) throws IOException {
         int i;
         Extent extent = aPGS.getExtent();
         if (extent == null) {
             extent = new Extent(0, 0, 0, 0);
         }
         bw.writeDoubleLE(extent.minX);
         bw.writeDoubleLE(extent.minY);
         bw.writeDoubleLE(extent.maxX);
         bw.writeDoubleLE(extent.maxY);
         bw.writeIntLE(aPGS.getNumParts());
         int numPoints = aPGS.getNumPoints();
         bw.writeIntLE(numPoints);
         for (i = 0; i < aPGS.getNumParts(); i++) {
             bw.writeIntLE(aPGS.parts[i]);
         }
         List<Coordinate> coordinates = aPGS.getCoordinates();
         for (i = 0; i < numPoints; i++) {
             bw.writeDoubleLE(coordinates.get(i).x);
             bw.writeDoubleLE(coordinates.get(i).y);
         }
         if (hasZM) {
             double[] zArray = aPGS.getZArray();
             double[] zRange = aPGS.getZRange();
             bw.writeDoubleLE(zRange[0]);
             bw.writeDoubleLE(zRange[1]);
             for (i = 0; i < numPoints; i++) {
                 bw.writeDoubleLE(zArray[i]);
             }
             double[] mArray = aPGS.getMArray();
             double[] mRange = aPGS.getMRange();
             bw.writeDoubleLE(mRange[0]);
             bw.writeDoubleLE(mRange[1]);
             for (i = 0; i < numPoints; i++) {
                 bw.writeDoubleLE(mArray[i]);
             }
         }
     }

     private static void writeHeader(EndianDataOutputStream bw, VectorLayer aLayer, int fileLength) throws IOException {
         writeHeader(bw, aLayer.getShapeType(), aLayer.getExtent(), fileLength);
     }

     private static void writeHeader(EndianDataOutputStream bw, GraphicCollection graphics, int fileLength) throws IOException {
         writeHeader(bw, ShapeFileType.fromShapeType(graphics.getShapeType()), graphics.getExtent(), fileLength);
     }

     private static void writeHeader(EndianDataOutputStream bw, ShapeFileType shapeType, Extent extent, int fileLength) throws IOException {
         int i;
         int FileCode = 9994;
         //FileCode = swapByteOrder(FileCode);
         int Unused = 0;
         //Unused = swapByteOrder(Unused);
         //FileLength = swapByteOrder(FileLength);
         int Version = 1000;
         int aShapeType = shapeType.getValue();

         bw.writeIntBE(FileCode);
         for (i = 0; i < 5; i++) {
             bw.writeIntBE(Unused);
         }
         bw.writeIntBE(fileLength);
         bw.writeIntLE(Version);
         bw.writeIntLE(aShapeType);
         bw.writeDoubleLE(extent.minX);
         bw.writeDoubleLE(extent.minY);
         bw.writeDoubleLE(extent.maxX);
         bw.writeDoubleLE(extent.maxY);
         for (i = 0; i < 4; i++) {
             bw.writeDoubleLE(0.0);
         }
     }

     private static void writeShxFile(String shxfilepath, VectorLayer aLayer) throws IOException {
         File shxFile = new File(shxfilepath);
         EndianDataOutputStream bw = new EndianDataOutputStream(new BufferedOutputStream(new FileOutputStream(shxFile)));

         //Write header
         int FileLength = aLayer.getShapeNum() * 4 + 50;
         writeHeader(bw, aLayer, FileLength);

         //Write content
         int OffSet, ContentLength;
         OffSet = 50;

         for (int i = 0; i < aLayer.getShapeNum(); i++) {
             Geometry aShape = aLayer.getShapes().get(i);
             ContentLength = getContentLength(aShape, aLayer.getShapeType());

             bw.writeIntBE(OffSet);
             bw.writeIntBE(ContentLength);

             OffSet = OffSet + 4 + ContentLength;
         }

         //Close
         bw.close();
     }

     private static void writeShxFile(String shxFilePath, GraphicCollection graphics) throws IOException {
         File shxFile = new File(shxFilePath);
         EndianDataOutputStream bw = new EndianDataOutputStream(new BufferedOutputStream(new FileOutputStream(shxFile)));

         //Write header
         int FileLength = graphics.getNumGraphics() * 4 + 50;
         writeHeader(bw, graphics, FileLength);

         //Write content
         int OffSet, ContentLength;
         OffSet = 50;

         for (int i = 0; i < graphics.getNumGraphics(); i++) {
             Geometry aShape = graphics.getShapes().get(i);
             ContentLength = getContentLength(aShape, ShapeFileType.fromShapeType(graphics.getShapeType()));

             bw.writeIntBE(OffSet);
             bw.writeIntBE(ContentLength);

             OffSet = OffSet + 4 + ContentLength;
         }

         //Close
         bw.close();
     }

     private static void writeDbfFile(String dbfFilePath, VectorLayer aLayer) {
         writeDbfFile(dbfFilePath, aLayer.getAttributeTable());
     }

     private static void writeDbfFile(String dbfFilePath, VectorLayer aLayer, String encoding) {
         writeDbfFile(dbfFilePath, aLayer.getAttributeTable(), encoding);
     }

     private static void writeDbfFile(String dbfFilePath, AttributeTable attrTable) {
         attrTable.saveAs(dbfFilePath, true);
     }

     private static void writeDbfFile(String dbfFilePath, AttributeTable attrTable, String encoding) {
         attrTable.setEncoding(encoding);
         attrTable.saveAs(dbfFilePath, true);
     }

     private static void writeProjFile(String projFilePath, VectorLayer layer) {
         writeProjFile(projFilePath, layer.getProjInfo());
     }

     private static void writeProjFile(String projFilePath, ProjectionInfo projectionInfo) {
         BufferedWriter sw = null;
         try {
             String esriString = projectionInfo.toEsriString();
             sw = new BufferedWriter(new FileWriter(new File(projFilePath)));
             sw.write(esriString);
             sw.flush();
             sw.close();
         } catch (IOException ex) {
             Logger.getLogger(ShapeFileManage.class.getName()).log(Level.SEVERE, null, ex);
         } finally {
             try {
                 sw.close();
             } catch (IOException ex) {
                 Logger.getLogger(ShapeFileManage.class.getName()).log(Level.SEVERE, null, ex);
             }
         }
     }

     /**
      * Swaps the byte order of an int32
      *
      * @param i Integer
      * @return Byte order swapped int
      */
     private static int swapByteOrder(int i) {
         byte[] buffer = intToBytes(i);
         return ((buffer[3] & 0xff) << 24) | ((buffer[2] & 0xff) << 16)
                 | ((buffer[1] & 0xff) << 8) | (buffer[0] & 0xff);
     }

     private static byte[] intToBytes(int i) {
         byte[] result = new byte[4];
         result[0] = (byte) ((i >> 24) & 0xFF);
         result[1] = (byte) ((i >> 16) & 0xFF);
         result[2] = (byte) ((i >> 8) & 0xFF);
         result[3] = (byte) (i & 0xFF);
         return result;
     }

     private static int bytesToInt(byte[] buffer){
         return ((buffer[3] & 0xff) << 24) | ((buffer[2] & 0xff) << 16)
                 | ((buffer[1] & 0xff) << 8) | (buffer[0] & 0xff);
     }
 }
