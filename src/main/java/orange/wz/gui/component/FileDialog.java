package orange.wz.gui.component;

import com.formdev.flatlaf.util.SystemFileChooser;
import orange.wz.gui.MainFrame;

import java.awt.*;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.prefs.Preferences;

public class FileDialog {
    private static final String LAST_LOCATION = "last";
    private static final String LAST_EXPORT_DIRECTORY = "lastExportDirectory";
    private static final Preferences prefs = Preferences.userNodeForPackage(FileDialog.class);

    /**
     * 文件选择器
     *
     * @param parent     父组件，可 null
     * @param title      对话框标题
     * @param allowMulti 是否允许多选
     * @param filters    扩展名过滤器，例如 {"txt","md"}，null = 不过滤
     * @return 用户选择的文件列表，取消选择返回空列表
     */
    public static List<File> chooseOpenFiles(Component parent, String title, boolean allowMulti, String[] filters) {
        List<File> result = new ArrayList<>();

        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileSelectionMode(SystemFileChooser.FILES_ONLY);
        chooser.setMultiSelectionEnabled(allowMulti);

        // 恢复上次目录
        String lastDir = prefs.get(LAST_LOCATION, null);
        if (lastDir != null) {
            chooser.setCurrentDirectory(new File(lastDir));
        }

        // 添加扩展名过滤
        if (filters != null && filters.length > 0) {
            String desc = String.join(", ", filters) + " " + MainFrame.i18n.get("test.temp0147");
            chooser.addChoosableFileFilter(new SystemFileChooser.FileNameExtensionFilter(desc, filters));
            chooser.setAcceptAllFileFilterUsed(false);
        }

        if (chooser.showOpenDialog(parent) == SystemFileChooser.APPROVE_OPTION) {
            File[] selected = chooser.getSelectedFiles();
            if (selected != null) {
                Collections.addAll(result, selected);
            }
        }

        if (!result.isEmpty()) {
            prefs.put(LAST_LOCATION, result.getFirst().toString());
        }

        return result;
    }

    /**
     * 文件夹选择器
     *
     * @param parent     父组件，可 null
     * @param title      对话框标题
     * @param allowMulti 是否允许多选
     * @return 用户选择的文件夹列表，取消选择返回空列表
     */
    public static List<File> chooseOpenFolders(Component parent, String title, boolean allowMulti) {
        return chooseOpenFolders(parent, title, allowMulti, LAST_LOCATION);
    }

    private static List<File> chooseOpenFolders(Component parent, String title, boolean allowMulti,
                                                String preferenceKey) {
        List<File> result = new ArrayList<>();

        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileSelectionMode(SystemFileChooser.DIRECTORIES_ONLY);
        chooser.setMultiSelectionEnabled(allowMulti);

        // 恢复上次目录
        String lastDir = prefs.get(preferenceKey, null);
        if (lastDir != null) {
            chooser.setCurrentDirectory(new File(lastDir));
        }

        if (chooser.showOpenDialog(parent) == SystemFileChooser.APPROVE_OPTION) {
            File[] selected = chooser.getSelectedFiles();
            if (selected != null) {
                Collections.addAll(result, selected);
            }
        }

        if (!result.isEmpty()) {
            prefs.put(preferenceKey, result.getFirst().toString());
        }

        return result;
    }

    public static List<File> chooseOpenFolders() {
        return chooseOpenFolders(null, MainFrame.i18n.get("test.temp0149"), true);
    }

    public static List<File> chooseOpenFiles(String[] filters) {
        return chooseOpenFiles(null, MainFrame.i18n.get("test.temp0148"), true, filters);
    }

    public static File chooseOpenFolder(String title) {
        List<File> selected = chooseOpenFolders(null, title, false);
        if (selected.isEmpty()) return null;
        return selected.getFirst();
    }

    public static File chooseExportFolder(String title) {
        List<File> selected = chooseOpenFolders(null, title, false, LAST_EXPORT_DIRECTORY);
        if (selected.isEmpty()) return null;
        return selected.getFirst();
    }

    public static File getLastExportFolder() {
        String path = prefs.get(LAST_EXPORT_DIRECTORY, null);
        if (path == null) return null;

        File folder = new File(path);
        return folder.isDirectory() ? folder : null;
    }

    public static File chooseOpenFile(String[] filters) {
        List<File> files = chooseOpenFiles(null, MainFrame.i18n.get("test.temp0148"), false, filters);
        if (files.isEmpty()) {
            return null;
        }
        return files.getFirst();
    }

    public static File chooseSaveFile(Component parent, String title, File defaultFile, String[] filters) {
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileSelectionMode(SystemFileChooser.FILES_ONLY);
        chooser.setMultiSelectionEnabled(false);

        // 添加扩展名过滤
        boolean hasFilter = filters != null && filters.length > 0;
        chooser.setSelectedFile(getChooserDefaultFile(defaultFile, filters));
        if (hasFilter) {
            String desc = String.join(", ", filters) + " " + MainFrame.i18n.get("test.temp0147");
            chooser.addChoosableFileFilter(new SystemFileChooser.FileNameExtensionFilter(desc, filters));
            chooser.setAcceptAllFileFilterUsed(false);
        }

        File file = null;
        if (chooser.showSaveDialog(parent) == SystemFileChooser.APPROVE_OPTION) {
            file = chooser.getSelectedFile();
            if (hasFilter) file = normalizeSaveFileExtension(file, filters);
        }

        return file;
    }

    static File getChooserDefaultFile(File defaultFile, String[] filters) {
        if (defaultFile == null || filters == null || filters.length == 0 || !isMac()) {
            return defaultFile;
        }

        String name = defaultFile.getName();
        for (String ext : filters) {
            String suffix = "." + ext;
            if (name.toLowerCase(Locale.ROOT).endsWith(suffix.toLowerCase(Locale.ROOT))) {
                return new File(defaultFile.getParentFile(), name.substring(0, name.length() - suffix.length()));
            }
        }
        return defaultFile;
    }

    static File normalizeSaveFileExtension(File file, String[] filters) {
        String name = file.getName();
        String lowerName = name.toLowerCase(Locale.ROOT);
        for (String ext : filters) {
            String suffix = "." + ext.toLowerCase(Locale.ROOT);
            if (lowerName.endsWith(suffix)) {
                String duplicateSuffix = suffix + suffix;
                while (lowerName.endsWith(duplicateSuffix)) {
                    name = name.substring(0, name.length() - suffix.length());
                    lowerName = name.toLowerCase(Locale.ROOT);
                }
                return new File(file.getParentFile(), name);
            }
        }
        return new File(file.getParentFile(), name + "." + filters[0]);
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }
}
