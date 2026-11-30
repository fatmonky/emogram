(ns emogram.export-test
  (:require [cljs.test :refer [deftest is testing]]
            [clojure.string :as str]
            [emogram.export.svg :refer [build-export-svg export-file-name]]
            [emogram.export.text :refer [fit-text wrap]]))

;; Every character is 0.6 x the font size wide.
(defn- measure [t size & _] (* (count t) size 0.6))

(defn- sticky [& {:as over}]
  (merge {:id "s1" :u 0.3 :v 0.5 :text "Got the offer" :w 150 :h 88 :ox 12 :oy -100 :hidden false :z 1} over))

(defn- gram [& {:as over}]
  (merge {:kind :gram :title "My Gram" :subtitle "Project" :anon false :exported-on "28 Nov 2026"
          :primer "Think about it" :start-label "When I joined" :stickies [(sticky)]
          :curve-on false :pins-only false :color "#2346a8"}
         over))

(defn- count-of [re s] (count (re-seq re s)))

(deftest wrap-and-fit-test
  (testing "wraps words to the width and splits words that are too long"
    ;; At size 10 each character is 6px wide.
    (is (= ["aa bb" "cc"] (wrap "aa bb cc" 10 30 measure)))
    (is (= ["aa" "bb" "cc"] (wrap "aa bb cc" 10 24 measure)))
    (is (= ["abcde" "fghij"] (wrap "abcdefghij" 10 30 measure)))
    (is (= ["one" "two"] (wrap "one\ntwo" 10 300 measure))))

  (testing "shrinks the font until the text fits, then clips with an ellipsis"
    (is (= 22 (:size (fit-text "Hi" {:w 150 :h 88} measure))))
    (let [long-fit (fit-text (str/join (repeat 400 "word ")) {:w 150 :h 88} measure)]
      (is (= 10 (:size long-fit)))
      (is (:clipped long-fit))
      (is (str/ends-with? (peek (:lines long-fit)) "…")))))

(deftest build-export-svg-test
  (testing "draws each Sticky in the Researcher's colour for it, yellow otherwise"
    (let [two [(sticky) (sticky :id "s2" :u 0.7 :text "Reorg")]
          plain (build-export-svg (gram :stickies two) measure)
          coloured (build-export-svg (gram :stickies two :sticky-colors {"s2" "blue"}) measure)]
      (is (str/includes? plain "fill=\"#ffe98a\""))
      (is (not (str/includes? plain "fill=\"#c7e3ff\"")))
      (is (str/includes? coloured "fill=\"#ffe98a\""))
      (is (str/includes? coloured "fill=\"#c7e3ff\""))))

  (testing "escapes what people typed"
    (let [svg (build-export-svg (gram :stickies [(sticky :text "<script>alert(1)</script> & co")]) measure)]
      (is (not (str/includes? svg "<script>")))
      (is (str/includes? svg "&lt;script&gt;"))
      (is (str/includes? svg "&amp; co"))))

  (testing "leaves hidden notes and pins-only notes out, but keeps the pins"
    (let [hidden (build-export-svg (gram :stickies [(sticky :hidden true)]) measure)]
      (is (not (str/includes? hidden "Got the offer")))
      (is (str/includes? hidden "<circle")))
    (is (not (str/includes? (build-export-svg (gram :pins-only true) measure) "Got the offer"))))

  (testing "draws the curve only once it's been drawn"
    (let [two [(sticky) (sticky :id "s2" :u 0.7 :v -0.4)]
          off (build-export-svg (gram :stickies two) measure)
          on (build-export-svg (gram :stickies two :curve-on true) measure)]
      (is (= (inc (count-of #"<path" off)) (count-of #"<path" on)))))

  (testing "marks the name-free version"
    (is (str/includes? (build-export-svg (gram :anon true) measure) "Names removed"))
    (is (not (str/includes? (build-export-svg (gram) measure) "Names removed"))))

  (testing "draws the Overlay legend, curves and highlights"
    (let [svg (build-export-svg {:kind :overlay :title "Overlay" :subtitle "x" :anon true :exported-on "today"
                                 :legend [{:label "Interviewee 1" :color "#111111" :start "Jan"}]
                                 :curves [{:color "#111111" :pins [{:u 0 :v 0} {:u 1 :v 1}]}]
                                 :regions [{:cells [[1 2]] :ids #{"a"} :band 0 :u0 0 :u1 0.1 :v-lo 0 :v-hi 0.1}]
                                 :grid {:cols 48 :rows 24}}
                                measure)]
      (is (str/includes? svg "Interviewee 1"))
      (is (str/includes? svg "fill-opacity=\"0.38\"")))))

(deftest export-file-name-test
  (testing "names the file after what was exported"
    (let [d (js/Date. 2026 10 28)]
      (is (= "emogram-overlay-names-removed-2026-11-28.png" (export-file-name "Overlay" true "png" d)))
      (is (= "emogram-chen-wei-s-gram-2026-11-28.pdf" (export-file-name "Chen Wei's Gram" false "pdf" d))))))
