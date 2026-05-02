package com.example.doc2pdf;

import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.util.List;
import java.util.Optional;

public class MainController {

    @FXML
    private ListView<FileItem> fileListView;
    
    @FXML
    private TextField outputDirTextField;
    
    @FXML
    private Button convertButton;
    
    @FXML
    private Button clearButton;
    
    @FXML
    private ProgressBar progressBar;
    
    @FXML
    private Label statusLabel;
    
    @FXML
    private VBox rootVBox;
    
    private final PdfConverterService converterService = new PdfConverterService();
    private File outputDirectory;

    @FXML
    public void initialize() {
        fileListView.setCellFactory(param -> new ListCell<FileItem>() {
            @Override
            protected void updateItem(FileItem item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item.getDisplayText());
                    if (item.isConverted()) {
                        setStyle("-fx-text-fill: green;");
                    } else if (item.hasError()) {
                        setStyle("-fx-text-fill: red;");
                    } else {
                        setStyle("");
                    }
                }
            }
        });
        
        progressBar.setProgress(0);
        statusLabel.setText("就绪 - 请添加Word文件 (.doc 或 .docx)");
        
        updateButtons();
    }

    @FXML
    private void handleAddFiles() {
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("选择Word文件");
        fileChooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Word文档 (*.doc, *.docx)", "*.doc", "*.docx"),
                new FileChooser.ExtensionFilter("所有文件", "*.*")
        );
        
        Stage stage = (Stage) rootVBox.getScene().getWindow();
        List<File> selectedFiles = fileChooser.showOpenMultipleDialog(stage);
        
        if (selectedFiles != null && !selectedFiles.isEmpty()) {
            for (File file : selectedFiles) {
                if (!isFileAlreadyAdded(file)) {
                    fileListView.getItems().add(new FileItem(file));
                }
            }
            updateButtons();
            statusLabel.setText("已添加 " + fileListView.getItems().size() + " 个文件");
        }
    }

    @FXML
    private void handleRemoveSelected() {
        FileItem selected = fileListView.getSelectionModel().getSelectedItem();
        if (selected != null) {
            fileListView.getItems().remove(selected);
            updateButtons();
            statusLabel.setText("已移除文件: " + selected.getFile().getName());
        }
    }

    @FXML
    private void handleClearAll() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle("确认清空");
        alert.setHeaderText(null);
        alert.setContentText("确定要清空所有文件吗？");
        
        Optional<ButtonType> result = alert.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK) {
            fileListView.getItems().clear();
            progressBar.setProgress(0);
            statusLabel.setText("就绪 - 请添加Word文件 (.doc 或 .docx)");
            updateButtons();
        }
    }

    @FXML
    private void handleSelectOutputDir() {
        javafx.stage.DirectoryChooser directoryChooser = new javafx.stage.DirectoryChooser();
        directoryChooser.setTitle("选择输出目录");
        
        if (outputDirectory != null && outputDirectory.exists()) {
            directoryChooser.setInitialDirectory(outputDirectory);
        }
        
        Stage stage = (Stage) rootVBox.getScene().getWindow();
        File selectedDir = directoryChooser.showDialog(stage);
        
        if (selectedDir != null) {
            outputDirectory = selectedDir;
            outputDirTextField.setText(selectedDir.getAbsolutePath());
        }
    }

    @FXML
    private void handleConvert() {
        if (fileListView.getItems().isEmpty()) {
            showAlert("提示", "请先添加要转换的Word文件", Alert.AlertType.INFORMATION);
            return;
        }
        
        File outputDir = getOutputDirectory();
        if (outputDir == null) {
            showAlert("提示", "请选择输出目录", Alert.AlertType.INFORMATION);
            return;
        }
        
        if (!outputDir.exists()) {
            boolean created = outputDir.mkdirs();
            if (!created) {
                showAlert("错误", "无法创建输出目录: " + outputDir.getAbsolutePath(), Alert.AlertType.ERROR);
                return;
            }
        }

        disableUI(true);
        
        Task<Void> convertTask = new Task<>() {
            @Override
            protected Void call() throws Exception {
                List<FileItem> items = fileListView.getItems();
                int total = items.size();
                
                for (int i = 0; i < total; i++) {
                    FileItem item = items.get(i);
                    if (item.isConverted()) {
                        continue;
                    }
                    
                    final int currentIndex = i;
                    Platform.runLater(() -> {
                        statusLabel.setText("正在转换: " + item.getFile().getName());
                    });
                    
                    try {
                        String sourceName = item.getFile().getName();
                        String targetName = sourceName.substring(0, sourceName.lastIndexOf('.')) + ".pdf";
                        File targetFile = new File(outputDir, targetName);
                        
                        converterService.convert(item.getFile(), targetFile);
                        
                        item.setConverted(true);
                        item.setError(null);
                        
                        Platform.runLater(() -> {
                            fileListView.refresh();
                        });
                        
                    } catch (Exception e) {
                        item.setConverted(false);
                        item.setError(e.getMessage());
                        
                        Platform.runLater(() -> {
                            fileListView.refresh();
                        });
                    }
                    
                    updateProgress(i + 1, total);
                }
                
                return null;
            }
        };
        
        progressBar.progressProperty().bind(convertTask.progressProperty());
        
        convertTask.setOnSucceeded(event -> {
            disableUI(false);
            progressBar.progressProperty().unbind();
            progressBar.setProgress(1);
            
            long successCount = fileListView.getItems().stream().filter(FileItem::isConverted).count();
            long totalCount = fileListView.getItems().size();
            
            statusLabel.setText("转换完成! 成功: " + successCount + "/" + totalCount);
            
            if (successCount == totalCount) {
                showAlert("完成", "所有文件转换成功！\n输出目录: " + outputDir.getAbsolutePath(), Alert.AlertType.INFORMATION);
            } else {
                showAlert("完成", "部分文件转换失败，请查看列表中的红色项目。\n输出目录: " + outputDir.getAbsolutePath(), Alert.AlertType.WARNING);
            }
        });
        
        convertTask.setOnFailed(event -> {
            disableUI(false);
            progressBar.progressProperty().unbind();
            Throwable ex = convertTask.getException();
            statusLabel.setText("转换出错: " + ex.getMessage());
            showAlert("错误", "转换过程中发生错误: " + ex.getMessage(), Alert.AlertType.ERROR);
        });
        
        new Thread(convertTask).start();
    }

    private File getOutputDirectory() {
        if (outputDirectory != null) {
            return outputDirectory;
        }
        
        String text = outputDirTextField.getText();
        if (text != null && !text.trim().isEmpty()) {
            return new File(text.trim());
        }
        
        if (!fileListView.getItems().isEmpty()) {
            return fileListView.getItems().get(0).getFile().getParentFile();
        }
        
        return null;
    }

    private boolean isFileAlreadyAdded(File file) {
        return fileListView.getItems().stream()
                .anyMatch(item -> item.getFile().getAbsolutePath().equals(file.getAbsolutePath()));
    }

    private void updateButtons() {
        boolean hasItems = !fileListView.getItems().isEmpty();
        convertButton.setDisable(!hasItems);
        clearButton.setDisable(!hasItems);
    }

    private void disableUI(boolean disable) {
        convertButton.setDisable(disable);
        clearButton.setDisable(disable);
    }

    private void showAlert(String title, String content, Alert.AlertType type) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }

    public static class FileItem {
        private final File file;
        private boolean converted;
        private String error;

        public FileItem(File file) {
            this.file = file;
            this.converted = false;
            this.error = null;
        }

        public File getFile() {
            return file;
        }

        public boolean isConverted() {
            return converted;
        }

        public void setConverted(boolean converted) {
            this.converted = converted;
        }

        public boolean hasError() {
            return error != null;
        }

        public String getError() {
            return error;
        }

        public void setError(String error) {
            this.error = error;
        }

        public String getDisplayText() {
            StringBuilder sb = new StringBuilder();
            sb.append(file.getName());
            
            if (converted) {
                sb.append(" [已转换]");
            } else if (error != null) {
                sb.append(" [失败: ").append(error).append("]");
            }
            
            return sb.toString();
        }
    }
}
