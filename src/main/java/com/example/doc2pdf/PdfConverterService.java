package com.example.doc2pdf;

import fr.opensagres.poi.xwpf.converter.pdf.PdfConverter;
import fr.opensagres.poi.xwpf.converter.pdf.PdfOptions;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.converter.PicturesManager;
import org.apache.poi.hwpf.converter.WordToHtmlConverter;
import org.apache.poi.hwpf.usermodel.PictureType;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.w3c.dom.Document;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

public class PdfConverterService {

    public void convert(File sourceFile, File targetFile) throws ConversionException {
        String fileName = sourceFile.getName().toLowerCase();
        
        try {
            if (fileName.endsWith(".docx")) {
                convertDocxToPdf(sourceFile, targetFile);
            } else if (fileName.endsWith(".doc")) {
                convertDocToPdf(sourceFile, targetFile);
            } else {
                throw new ConversionException("不支持的文件格式: " + fileName);
            }
        } catch (ConversionException e) {
            throw e;
        } catch (Exception e) {
            throw new ConversionException("转换失败: " + e.getMessage(), e);
        }
    }

    private void convertDocxToPdf(File sourceFile, File targetFile) throws Exception {
        try (InputStream inputStream = new FileInputStream(sourceFile);
             XWPFDocument document = new XWPFDocument(inputStream);
             OutputStream outputStream = new FileOutputStream(targetFile)) {
            
            PdfOptions options = PdfOptions.create();
            PdfConverter.getInstance().convert(document, outputStream, options);
        }
    }

    private void convertDocToPdf(File sourceFile, File targetFile) throws Exception {
        try (InputStream inputStream = new FileInputStream(sourceFile);
             HWPFDocument hwpfDocument = new HWPFDocument(inputStream)) {
            
            Path tempHtmlPath = Files.createTempFile("doc2pdf_" + UUID.randomUUID(), ".html");
            File tempHtmlFile = tempHtmlPath.toFile();
            
            try {
                Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
                WordToHtmlConverter wordToHtmlConverter = new WordToHtmlConverter(document);
                
                wordToHtmlConverter.setPicturesManager(new PicturesManager() {
                    @Override
                    public String savePicture(byte[] content, PictureType pictureType, String suggestedName,
                                              float widthInches, float heightInches) {
                        return suggestedName;
                    }
                });
                
                wordToHtmlConverter.processDocument(hwpfDocument);
                
                try (FileOutputStream fos = new FileOutputStream(tempHtmlFile)) {
                    Transformer serializer = TransformerFactory.newInstance().newTransformer();
                    serializer.setOutputProperty(OutputKeys.ENCODING, "utf-8");
                    serializer.setOutputProperty(OutputKeys.INDENT, "yes");
                    serializer.setOutputProperty(OutputKeys.METHOD, "html");
                    serializer.transform(
                            new DOMSource(wordToHtmlConverter.getDocument()),
                            new StreamResult(fos));
                }
                
                convertHtmlToPdf(tempHtmlFile, targetFile);
            } finally {
                if (tempHtmlFile.exists()) {
                    tempHtmlFile.delete();
                }
            }
        }
    }

    private void convertHtmlToPdf(File htmlFile, File pdfFile) throws Exception {
        com.itextpdf.kernel.pdf.PdfWriter writer = new com.itextpdf.kernel.pdf.PdfWriter(pdfFile);
        com.itextpdf.kernel.pdf.PdfDocument pdfDoc = new com.itextpdf.kernel.pdf.PdfDocument(writer);
        
        try {
            com.itextpdf.layout.Document document = new com.itextpdf.layout.Document(pdfDoc);
            String htmlContent = new String(Files.readAllBytes(htmlFile.toPath()), java.nio.charset.StandardCharsets.UTF_8);
            
            java.util.List<com.itextpdf.layout.element.IElement> elements = 
                com.itextpdf.html2pdf.HtmlConverter.convertToElements(htmlContent);
            
            for (com.itextpdf.layout.element.IElement element : elements) {
                if (element instanceof com.itextpdf.layout.element.IBlockElement) {
                    document.add((com.itextpdf.layout.element.IBlockElement) element);
                }
            }
            document.close();
        } catch (Exception e) {
            pdfDoc.close();
            throw e;
        }
    }

    public static class ConversionException extends Exception {
        public ConversionException(String message) {
            super(message);
        }
        
        public ConversionException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
