package com.quickime;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 轻量拼音引擎：从 assets/pinyin.txt 读取「拼音 \t 词 \t 权重」。
 * 支持整串匹配、前缀匹配，以及按音节切分后的逐段候选
 * （长拼音也能一个字一个字地选）。
 */
public class PinyinEngine {

    /** 一条候选：上屏 word，消耗 consume 个已输入的拼音字符。 */
    public static class Candidate {
        public final String word;
        public final int consume;
        public final int weight;
        public final int priority; // 0 = 整串精确匹配，1 = 其他

        Candidate(String word, int consume, int weight, int priority) {
            this.word = word;
            this.consume = consume;
            this.weight = weight;
            this.priority = priority;
        }
    }

    private static class Entry {
        final String word;
        final String pinyin;
        final int weight;

        Entry(String word, String pinyin, int weight) {
            this.word = word;
            this.pinyin = pinyin;
            this.weight = weight;
        }
    }

    // 标准汉语拼音音节表，用于长拼音切分（不依赖词库是否收录某个单字）
    private static final String SYLLABLE_TEXT =
            "a ai an ang ao ba bai ban bang bao bei ben beng bi bian biao bie bin bing bo bu " +
            "ca cai can cang cao ce cen ceng cha chai chan chang chao che chen cheng chi chong " +
            "chou chu chua chuai chuan chuang chui chun chuo ci cong cou cu cuan cui cun cuo " +
            "da dai dan dang dao de dei deng di dia dian diang diao die ding diu dong dou du " +
            "duan dui dun duo e ei en eng er fa fan fang fei fen feng fo fou fu ga gai gan gang " +
            "gao ge gei gen geng gong gou gu gua guai guan guang gui gun guo ha hai han hang hao " +
            "he hei hen heng hong hou hu hua huai huan huang hui hun huo ji jia jian jiang jiao " +
            "jie jin jing jiong jiu ju juan jue jun ka kai kan kang kao ke ken keng kong kou ku " +
            "kua kuai kuan kuang kui kun kuo la lai lan lang lao le lei leng li lia lian liang " +
            "liao lie lin ling liu long lou lu luan lun luo lv lve ma mai man mang mao me mei men " +
            "meng mi mian miao mie min ming miu mo mou mu na nai nan nang nao ne nei nen neng ni " +
            "nian niang niao nie nin ning niu nong nu nuan nuo nv nve o ou pa pai pan pang pao pei " +
            "pen peng pi pian piao pie pin ping po pou pu qi qia qian qiang qiao qie qin qing " +
            "qiong qiu qu quan que qun ran rang rao re ren reng ri rong rou ru rua ruan rui run " +
            "ruo sa sai san sang sao se sen seng sha shai shan shang shao she shei shen sheng shi " +
            "shou shu shua shuai shuan shuang shui shun shuo si song sou su suan sui sun suo ta " +
            "tai tan tang tao te teng ti tian tiao tie ting tong tou tu tuan tui tun tuo wa wai wan " +
            "wang wei wen weng wo wu xi xia xian xiang xiao xie xin xing xiong xiu xu xuan xue xun " +
            "ya yan yang yao ye yi yin ying yong you yu yuan yue yun za zai zan zang zao ze zei zen " +
            "zeng zha zhai zhan zhang zhao zhe zhei zhen zheng zhi zhong zhou zhu zhua zhuai zhuan " +
            "zhuang zhui zhun zhuo zi zong zou zu zuan zui zun zuo";

    private final Map<String, List<Entry>> index = new HashMap<>();
    private final List<String> keys = new ArrayList<>();
    private final Set<String> syllables = new HashSet<>();

    public PinyinEngine(Context context) {
        Collections.addAll(syllables, SYLLABLE_TEXT.split(" "));
        load(context);
    }

    private void load(Context context) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(context.getAssets().open("pinyin.txt"), "UTF-8"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\t");
                if (parts.length < 3) {
                    continue;
                }
                String pinyin = parts[0].trim().toLowerCase(Locale.US);
                String word = parts[1].trim();
                if (pinyin.isEmpty() || word.isEmpty()) {
                    continue;
                }
                int weight;
                try {
                    weight = Integer.parseInt(parts[2].trim());
                } catch (NumberFormatException e) {
                    weight = 0;
                }
                Entry entry = new Entry(word, pinyin, weight);
                index.computeIfAbsent(pinyin, k -> new ArrayList<>()).add(entry);
                // 单字条目的拼音就是一个合法音节，用它来做切分词典
                if (word.length() == 1 && pinyin.length() >= 1 && pinyin.length() <= 6) {
                    syllables.add(pinyin);
                }
            }
        } catch (Exception ignored) {
            // 词库缺失时保持空索引，输入法仍可打英文和快捷短语
        }

        keys.addAll(index.keySet());
        Collections.sort(keys);
        for (List<Entry> list : index.values()) {
            list.sort(Comparator.comparingInt((Entry e) -> e.weight).reversed()
                    .thenComparing(e -> e.word));
        }
    }

    private String normalize(String input) {
        return input == null ? "" : input.toLowerCase(Locale.US).replace("ü", "v");
    }

    /** 贪心最长匹配，把拼音串切成音节，如 woaini → [wo, ai, ni]。 */
    private List<String> splitSyllables(String input) {
        List<String> result = new ArrayList<>();
        int i = 0;
        while (i < input.length()) {
            int found = 0;
            int maxLen = Math.min(6, input.length() - i);
            for (int len = maxLen; len >= 1; len--) {
                String part = input.substring(i, i + len);
                if (syllables.contains(part)) {
                    found = len;
                    break;
                }
            }
            if (found == 0) {
                found = 1;
            }
            result.add(input.substring(i, i + found));
            i += found;
        }
        return result;
    }

    /**
     * 生成候选。整串匹配优先；没有整词时按音节切开，
     * 提供从开头起的 1~3 个音节对应的词，用户可以一个一个选。
     */
    public List<Candidate> candidates(String input, int limit) {
        String key = normalize(input);
        if (key.isEmpty()) {
            return Collections.emptyList();
        }

        List<Candidate> result = new ArrayList<>();

        // 1. 整串精确匹配
        List<Entry> exact = index.get(key);
        if (exact != null) {
            for (Entry e : exact) {
                result.add(new Candidate(e.word, key.length(), e.weight, 0));
            }
        }

        // 2. 整串前缀匹配（词还没输完）
        for (String candidate : keys) {
            if (candidate.compareTo(key) < 0) {
                continue;
            }
            if (!candidate.startsWith(key)) {
                break;
            }
            if (!candidate.equals(key)) {
                List<Entry> entries = index.get(candidate);
                if (entries != null) {
                    for (Entry e : entries) {
                        result.add(new Candidate(e.word, key.length(), e.weight, 1));
                    }
                }
            }
        }

        // 3. 逐段：从开头取 1~3 个音节组成的拼音串，在词库里找词
        List<String> segs = splitSyllables(key);
        int maxN = Math.min(3, segs.size());
        for (int n = 1; n <= maxN; n++) {
            StringBuilder sb = new StringBuilder();
            for (int j = 0; j < n; j++) {
                sb.append(segs.get(j));
            }
            String part = sb.toString();
            if (part.equals(key)) {
                continue; // 已由整串处理
            }
            List<Entry> entries = index.get(part);
            if (entries != null) {
                for (Entry e : entries) {
                    result.add(new Candidate(e.word, part.length(), e.weight, 1));
                }
            }
        }

        result.sort(Comparator
                .comparingInt((Candidate c) -> c.priority)
                .thenComparing(Comparator.comparingInt((Candidate c) -> c.consume).reversed())
                .thenComparing(Comparator.comparingInt((Candidate c) -> c.weight).reversed())
                .thenComparing(c -> c.word));

        Set<String> seen = new HashSet<>();
        List<Candidate> unique = new ArrayList<>();
        for (Candidate c : result) {
            if (seen.add(c.word)) {
                unique.add(c);
                if (unique.size() >= limit) {
                    break;
                }
            }
        }
        if (unique.isEmpty()) {
            // 完全无法识别时，至少允许把原样拼音上屏
            unique.add(new Candidate(key, key.length(), 0, 1));
        }
        return unique;
    }
}
