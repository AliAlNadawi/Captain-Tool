#ifndef ZCORE_RECOVERY_ENGINE_H
#define ZCORE_RECOVERY_ENGINE_H

#include <string>
#include <vector>

namespace ZArchive {

    class RecoveryEngine {
    public:
        /**
         * Adds recovery records to an archive to allow future repair of corruption.
         * Uses Reed-Solomon or XOR Parity depending on requirements.
         */
        static bool AddRecoveryRecord(const std::string& archivePath, int percentage);

        /**
         * Repairs a corrupted archive using structural analysis and recovery records.
         */
        static bool RepairArchive(const std::string& archivePath, const std::string& outputPath);

    private:
        static void ComputeParity(const std::vector<unsigned char>& data, std::vector<unsigned char>& parity);
    };

}

#endif // ZCORE_RECOVERY_ENGINE_H
