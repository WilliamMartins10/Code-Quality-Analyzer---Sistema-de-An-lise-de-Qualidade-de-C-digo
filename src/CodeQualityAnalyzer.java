import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Code Quality Analyzer - Ferramenta de Análise de Qualidade de Código Java
 * Analisa métricas de complexidade, estilo e boas práticas em projetos Java
 * 
 * @author Willy
 * @version 1.0
 * @since 2025
 */
public class CodeQualityAnalyzer {
    
    // Métricas coletadas
    private static class CodeMetrics {
        private int totalLines = 0;
        private int codeLines = 0;
        private int commentLines = 0;
        private int blankLines = 0;
        private int totalMethods = 0;
        private int totalClasses = 0;
        private int complexMethods = 0; // Métodos com mais de 20 linhas
        private int totalImports = 0;
        private Map<String, Integer> classComplexity = new HashMap<>();
        private List<String> suggestions = new ArrayList<>();
        private Map<String, Integer> keywordFrequency = new HashMap<>();
        
        public double getCommentRatio() {
            return codeLines > 0 ? (double) commentLines / codeLines * 100 : 0;
        }
        
        public double getAverageMethodsPerClass() {
            return totalClasses > 0 ? (double) totalMethods / totalClasses : 0;
        }
    }
    
    // Analisador principal
    public static class Analyzer {
        private final CodeMetrics metrics = new CodeMetrics();
        private final ExecutorService executor = Executors.newFixedThreadPool(4);
        
        public CodeMetrics analyzeProject(String projectPath) throws IOException {
            Path path = Paths.get(projectPath);
            
            if (!Files.exists(path)) {
                throw new IOException("Caminho não encontrado: " + projectPath);
            }
            
            System.out.println("🔍 Iniciando análise do projeto: " + projectPath);
            System.out.println("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━\n");
            
            List<Path> javaFiles = findJavaFiles(path);
            System.out.println("📁 Arquivos Java encontrados: " + javaFiles.size());
            
            // Análise paralela dos arquivos
            List<Future<?>> futures = javaFiles.stream()
                .map(file -> executor.submit(() -> analyzeFile(file)))
                .collect(Collectors.toList());
            
            // Aguarda conclusão
            futures.forEach(f -> {
                try {
                    f.get();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
            
            executor.shutdown();
            generateSuggestions();
            
            return metrics;
        }
        
        private List<Path> findJavaFiles(Path path) throws IOException {
            try (Stream<Path> walk = Files.walk(path)) {
                return walk.filter(p -> p.toString().endsWith(".java"))
                          .collect(Collectors.toList());
            }
        }
        
        private void analyzeFile(Path file) {
            try {
                List<String> lines = Files.readAllLines(file);
                boolean inBlockComment = false;
                int methodLines = 0;
                boolean inMethod = false;
                int braceCount = 0;
                
                for (String line : lines) {
                    String trimmed = line.trim();
                    
                    synchronized (metrics) {
                        metrics.totalLines++;
                        
                        // Análise de comentários
                        if (trimmed.startsWith("/*")) {
                            inBlockComment = true;
                        }
                        
                        if (inBlockComment || trimmed.startsWith("//")) {
                            metrics.commentLines++;
                            if (trimmed.endsWith("*/")) {
                                inBlockComment = false;
                            }
                            continue;
                        }
                        
                        // Linhas em branco
                        if (trimmed.isEmpty()) {
                            metrics.blankLines++;
                            continue;
                        }
                        
                        metrics.codeLines++;
                        
                        // Detecta classes
                        if (trimmed.contains("class ") && !trimmed.startsWith("//")) {
                            metrics.totalClasses++;
                            String className = extractClassName(trimmed);
                            if (className != null) {
                                metrics.classComplexity.put(className, 0);
                            }
                        }
                        
                        // Detecta métodos
                        if (isMethodDeclaration(trimmed)) {
                            metrics.totalMethods++;
                            inMethod = true;
                            methodLines = 0;
                        }
                        
                        // Conta linhas do método
                        if (inMethod) {
                            methodLines++;
                            braceCount += countChar(trimmed, '{') - countChar(trimmed, '}');
                            
                            if (braceCount == 0 && methodLines > 1) {
                                if (methodLines > 20) {
                                    metrics.complexMethods++;
                                }
                                inMethod = false;
                            }
                        }
                        
                        // Detecta imports
                        if (trimmed.startsWith("import ")) {
                            metrics.totalImports++;
                        }
                        
                        // Análise de palavras-chave
                        analyzeKeywords(trimmed);
                    }
                }
                
            } catch (IOException e) {
                System.err.println("Erro ao analisar arquivo: " + file);
            }
        }
        
        private boolean isMethodDeclaration(String line) {
            return (line.contains("public ") || line.contains("private ") || 
                    line.contains("protected ")) && 
                   (line.contains("(") && line.contains(")")) &&
                   !line.contains("class ") && !line.contains("interface ");
        }
        
        private String extractClassName(String line) {
            int classIndex = line.indexOf("class ");
            if (classIndex != -1) {
                String afterClass = line.substring(classIndex + 6).trim();
                int spaceIndex = afterClass.indexOf(' ');
                int braceIndex = afterClass.indexOf('{');
                
                int endIndex = Math.min(
                    spaceIndex == -1 ? afterClass.length() : spaceIndex,
                    braceIndex == -1 ? afterClass.length() : braceIndex
                );
                
                return afterClass.substring(0, endIndex).trim();
            }
            return null;
        }
        
        private int countChar(String str, char c) {
            return (int) str.chars().filter(ch -> ch == c).count();
        }
        
        private void analyzeKeywords(String line) {
            String[] keywords = {"if", "for", "while", "try", "catch", "switch", 
                                "synchronized", "volatile", "final", "static"};
            
            for (String keyword : keywords) {
                if (line.contains(keyword + " ") || line.contains(keyword + "(")) {
                    metrics.keywordFrequency.merge(keyword, 1, Integer::sum);
                }
            }
        }
        
        private void generateSuggestions() {
            // Gera sugestões baseadas nas métricas
            if (metrics.getCommentRatio() < 10) {
                metrics.suggestions.add("⚠️ Baixa proporção de comentários (" + 
                    String.format("%.1f%%", metrics.getCommentRatio()) + 
                    "). Considere adicionar mais documentação.");
            }
            
            if (metrics.complexMethods > 0) {
                metrics.suggestions.add("⚠️ " + metrics.complexMethods + 
                    " método(s) com mais de 20 linhas. Considere refatoração.");
            }
            
            if (metrics.getAverageMethodsPerClass() > 10) {
                metrics.suggestions.add("⚠️ Alta média de métodos por classe (" + 
                    String.format("%.1f", metrics.getAverageMethodsPerClass()) + 
                    "). Considere aplicar Single Responsibility Principle.");
            }
            
            if (metrics.keywordFrequency.getOrDefault("try", 0) < 
                metrics.totalMethods * 0.1) {
                metrics.suggestions.add("💡 Baixo uso de tratamento de exceções. " +
                    "Verifique se erros estão sendo tratados adequadamente.");
            }
            
            if (metrics.suggestions.isEmpty()) {
                metrics.suggestions.add("✅ Código bem estruturado! Nenhum problema crítico detectado.");
            }
        }
    }
    
    // Gerador de relatório
    public static class ReportGenerator {
        
        public void generateReport(CodeMetrics metrics, String outputPath) throws IOException {
            String timestamp = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            
            String fileName = "code_analysis_report_" + timestamp + ".html";
            Path reportPath = Paths.get(outputPath, fileName);
            
            String html = generateHTML(metrics);
            Files.write(reportPath, html.getBytes());
            
            System.out.println("\n📊 Relatório gerado: " + reportPath.toAbsolutePath());
        }
        
        private String generateHTML(CodeMetrics metrics) {
            StringBuilder html = new StringBuilder();
            
            html.append("<!DOCTYPE html>\n<html>\n<head>\n");
            html.append("<title>Code Quality Analysis Report</title>\n");
            html.append("<meta charset='UTF-8'>\n");
            html.append("<style>\n");
            html.append("body { font-family: 'Segoe UI', Arial, sans-serif; ");
            html.append("background: linear-gradient(135deg, #667eea 0%, #764ba2 100%); ");
            html.append("padding: 20px; color: #333; }\n");
            html.append(".container { max-width: 1200px; margin: 0 auto; ");
            html.append("background: white; border-radius: 10px; padding: 30px; ");
            html.append("box-shadow: 0 10px 30px rgba(0,0,0,0.3); }\n");
            html.append("h1 { color: #764ba2; border-bottom: 3px solid #667eea; ");
            html.append("padding-bottom: 10px; }\n");
            html.append(".metric-card { background: #f8f9fa; border-radius: 8px; ");
            html.append("padding: 15px; margin: 10px 0; border-left: 4px solid #667eea; }\n");
            html.append(".metric-value { font-size: 2em; color: #764ba2; font-weight: bold; }\n");
            html.append(".metric-label { color: #666; margin-top: 5px; }\n");
            html.append(".grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(250px, 1fr)); ");
            html.append("gap: 20px; margin: 20px 0; }\n");
            html.append(".suggestion { background: #fff3cd; border-left: 4px solid #ffc107; ");
            html.append("padding: 10px; margin: 10px 0; border-radius: 4px; }\n");
            html.append(".chart { margin: 20px 0; }\n");
            html.append("</style>\n</head>\n<body>\n");
            
            html.append("<div class='container'>\n");
            html.append("<h1>📊 Relatório de Análise de Qualidade de Código</h1>\n");
            html.append("<p><strong>Data:</strong> ").append(LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"))).append("</p>\n");
            
            // Métricas principais
            html.append("<h2>📈 Métricas Principais</h2>\n");
            html.append("<div class='grid'>\n");
            
            addMetricCard(html, "Total de Linhas", String.valueOf(metrics.totalLines), "📝");
            addMetricCard(html, "Linhas de Código", String.valueOf(metrics.codeLines), "💻");
            addMetricCard(html, "Linhas de Comentário", String.valueOf(metrics.commentLines), "💬");
            addMetricCard(html, "Classes", String.valueOf(metrics.totalClasses), "📦");
            addMetricCard(html, "Métodos", String.valueOf(metrics.totalMethods), "⚙️");
            addMetricCard(html, "Taxa de Comentários", 
                String.format("%.1f%%", metrics.getCommentRatio()), "📊");
            
            html.append("</div>\n");
            
            // Análise de Complexidade
            html.append("<h2>🔍 Análise de Complexidade</h2>\n");
            html.append("<div class='grid'>\n");
            
            addMetricCard(html, "Métodos Complexos", String.valueOf(metrics.complexMethods), "⚠️");
            addMetricCard(html, "Média Métodos/Classe", 
                String.format("%.1f", metrics.getAverageMethodsPerClass()), "📐");
            addMetricCard(html, "Total de Imports", String.valueOf(metrics.totalImports), "📚");
            
            html.append("</div>\n");
            
            // Sugestões
            html.append("<h2>💡 Sugestões de Melhoria</h2>\n");
            for (String suggestion : metrics.suggestions) {
                html.append("<div class='suggestion'>").append(suggestion).append("</div>\n");
            }
            
            // Keywords mais usadas
            if (!metrics.keywordFrequency.isEmpty()) {
                html.append("<h2>🔤 Palavras-chave Mais Utilizadas</h2>\n");
                html.append("<div class='metric-card'>\n");
                metrics.keywordFrequency.entrySet().stream()
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .limit(5)
                    .forEach(entry -> {
                        html.append("<strong>").append(entry.getKey()).append(":</strong> ")
                            .append(entry.getValue()).append(" ocorrências<br>\n");
                    });
                html.append("</div>\n");
            }
            
            html.append("</div>\n</body>\n</html>");
            
            return html.toString();
        }
        
        private void addMetricCard(StringBuilder html, String label, String value, String emoji) {
            html.append("<div class='metric-card'>\n");
            html.append("<div class='metric-value'>").append(emoji).append(" ").append(value).append("</div>\n");
            html.append("<div class='metric-label'>").append(label).append("</div>\n");
            html.append("</div>\n");
        }
    }
    
    // Método principal
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        
        System.out.println("╔═══════════════════════════════════════════════════╗");
        System.out.println("║     🚀 CODE QUALITY ANALYZER v1.0                 ║");
        System.out.println("║     Análise Avançada de Qualidade de Código Java  ║");
        System.out.println("╚═══════════════════════════════════════════════════╝\n");
        
        System.out.print("Digite o caminho do projeto Java para análise: ");
        String projectPath = scanner.nextLine().trim();
        
        if (projectPath.isEmpty()) {
            projectPath = "."; // Diretório atual como padrão
        }
        
        try {
            Analyzer analyzer = new Analyzer();
            CodeMetrics metrics = analyzer.analyzeProject(projectPath);
            
            // Exibe resultados no console
            System.out.println("\n═══════════════════════════════════════════");
            System.out.println("📊 RESULTADOS DA ANÁLISE");
            System.out.println("═══════════════════════════════════════════\n");
            
            System.out.println("📝 Estatísticas Gerais:");
            System.out.println("   • Total de linhas: " + metrics.totalLines);
            System.out.println("   • Linhas de código: " + metrics.codeLines);
            System.out.println("   • Linhas de comentário: " + metrics.commentLines);
            System.out.println("   • Linhas em branco: " + metrics.blankLines);
            
            System.out.println("\n📦 Estrutura do Código:");
            System.out.println("   • Classes: " + metrics.totalClasses);
            System.out.println("   • Métodos: " + metrics.totalMethods);
            System.out.println("   • Imports: " + metrics.totalImports);
            
            System.out.println("\n📈 Métricas de Qualidade:");
            System.out.println("   • Taxa de comentários: " + 
                String.format("%.1f%%", metrics.getCommentRatio()));
            System.out.println("   • Média métodos/classe: " + 
                String.format("%.1f", metrics.getAverageMethodsPerClass()));
            System.out.println("   • Métodos complexos (>20 linhas): " + metrics.complexMethods);
            
            System.out.println("\n💡 Sugestões:");
            metrics.suggestions.forEach(s -> System.out.println("   " + s));
            
            // Gera relatório HTML
            System.out.print("\nDeseja gerar um relatório HTML? (S/N): ");
            String response = scanner.nextLine().trim();
            
            if (response.equalsIgnoreCase("S")) {
                ReportGenerator reporter = new ReportGenerator();
                reporter.generateReport(metrics, ".");
            }
            
            System.out.println("\n✨ Análise concluída com sucesso!");
            
        } catch (IOException e) {
            System.err.println("❌ Erro: " + e.getMessage());
        } finally {
            scanner.close();
        }
    }
}