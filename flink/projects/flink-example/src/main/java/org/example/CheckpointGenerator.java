package org.example;

import org.apache.flink.api.common.functions.RichFlatMapFunction;
import org.apache.flink.api.common.state.ValueState;
import org.apache.flink.api.common.state.ValueStateDescriptor;
import org.apache.flink.api.common.typeinfo.Types;
import org.apache.flink.configuration.CheckpointingOptions;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.configuration.MemorySize;
import org.apache.flink.streaming.api.datastream.DataStream;
import org.apache.flink.streaming.api.environment.StreamExecutionEnvironment;
import org.apache.flink.streaming.api.functions.source.SourceFunction;
import org.apache.flink.runtime.state.storage.FileSystemCheckpointStorage;;
import org.apache.flink.util.Collector;

public class CheckpointGenerator {

    public static void main(String[] args) throws Exception {
        // 0. [선택] 상태 크기가 작아도 무조건 별도 파일로 저장하도록 설정 (기본값: 20kb -> 0b)
        Configuration conf = new Configuration();
        conf.set(CheckpointingOptions.FS_SMALL_FILE_THRESHOLD, MemorySize.parse("0b"));
        StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment(conf);

        // 1. 실행 환경 설정
        // StreamExecutionEnvironment env = StreamExecutionEnvironment.getExecutionEnvironment();

        // ==========================================
        // [핵심] 체크포인트 설정
        // ==========================================

        // 1) 3초마다 체크포인트 실행
        env.enableCheckpointing(3000);

        // 2) 체크포인트 저장 위치 설정
        // Windows 예시: "file:///C:/Temp/flink-checkpoints"
        // Mac/Linux 예시: "file:///tmp/flink-checkpoints"
        String checkpointPath = "file:///tmp/flink-checkpoints";
        env.getCheckpointConfig().setCheckpointStorage(new FileSystemCheckpointStorage(checkpointPath));

        // ==========================================
        // [로직] 데이터 소스 및 상태 처리
        // ==========================================

        DataStream<Long> sourceStream = env
                .addSource(new SimpleNumberSource())
                .name("Number-Source")
                .uid("source-uid"); // Metadata에서 식별하기 쉽게 UID 설정

        sourceStream
                .keyBy(number -> number % 2) // 홀수(1), 짝수(0) 로 키를 나눔
                .flatMap(new StatefulSumFunction())
                .name("Sum-Operator")
                .uid("sum-operator-uid") // Metadata에서 식별하기 쉽게 UID 설정
                .print();

        env.execute("Checkpoint Generator Job");
    }

    // 1초마다 숫자를 1씩 증가시키며 발행하는 소스
    public static class SimpleNumberSource implements SourceFunction<Long> {
        private volatile boolean isRunning = true;
        private long counter = 1;

        @Override
        public void run(SourceContext<Long> ctx) throws Exception {
            while (isRunning) {
                synchronized (ctx.getCheckpointLock()) {
                    ctx.collect(counter++);
                }
                Thread.sleep(1000); // 1초 대기
            }
        }

        @Override
        public void cancel() {
            isRunning = false;
        }
    }

    // 상태(ValueState)를 사용하여 누적 합계를 계산하는 함수
    public static class StatefulSumFunction extends RichFlatMapFunction<Long, String> {
        // Flink가 관리하는 상태 변수
        private transient ValueState<Long> sumState;

        @Override
        public void open(Configuration parameters) {
            // 상태 정의 (이름: "running-sum")
            ValueStateDescriptor<Long> descriptor =
                    new ValueStateDescriptor<>("running-sum", Types.LONG);
            sumState = getRuntimeContext().getState(descriptor);
        }

        @Override
        public void flatMap(Long value, Collector<String> out) throws Exception {
            // 1. 현재 상태 값 읽기
            Long currentSum = sumState.value();
            if (currentSum == null) {
                currentSum = 0L;
            }

            // 2. 상태 업데이트
            currentSum += value;
            sumState.update(currentSum);

            // 3. Subtask 번호 확인
            int subtask = getRuntimeContext().getIndexOfThisSubtask();

            // 4. 결과 출력
            out.collect(String.format("Key: %d, New Value: %d, Total Sum: %d, Subtask: %d",
                    value % 2, value, currentSum, subtask));
        }
    }
}
